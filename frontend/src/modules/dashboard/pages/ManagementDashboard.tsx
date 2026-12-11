import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  Building2,
  DollarSign,
  Globe2,
  LayoutDashboard,
  LogOut,
  MapPin,
  Percent,
  RefreshCw,
  Sparkles,
  TrendingUp,
  UserCheck,
  Users,
} from 'lucide-react';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import Select from '../../../core/components/ui/Select';
import { getUserRoles } from '../../auth/utils/token.utils';
import { dashboardService } from '../services/dashboard.service';
import type {
  DashboardKpiResponse,
  DashboardScope,
  DatePresetKey,
  ExecutiveBiReportResponse,
  OccupancyTrendDto,
  RevenueTrendDto,
  StaffScopeInfo,
} from '../types/dashboard.types';

const BI_ROLES = [
  'CHAIN_ADMIN',
  'CHAIN_EXECUTIVE',
  'REGION_MANAGER',
  'PROPERTY_MANAGER',
  'FINANCE',
];

function getTodayVn(): string {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date());
}

function shiftDate(isoDate: string, deltaDays: number): string {
  const date = new Date(`${isoDate}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + deltaDays);
  return date.toISOString().slice(0, 10);
}

function getMonthStart(isoDate: string): string {
  return `${isoDate.slice(0, 8)}01`;
}

function countDaysInclusive(startDate: string, endDate: string): number {
  const start = new Date(`${startDate}T00:00:00Z`).getTime();
  const end = new Date(`${endDate}T00:00:00Z`).getTime();
  return Math.floor((end - start) / 86_400_000) + 1;
}

export const ManagementDashboard: React.FC = () => {
  const userRoles = useMemo(() => getUserRoles(), []);
  const hasBiAccess = useMemo(() => userRoles.some((r) => BI_ROLES.includes(r)), [userRoles]);

  const initialToday = useMemo(() => getTodayVn(), []);

  const [scope, setScope] = useState<DashboardScope>('HOTEL');
  const [hotelId, setHotelId] = useState<number>(0);
  const [regionId, setRegionId] = useState<number>(0);

  const [hotels, setHotels] = useState<{ id: number; name: string; regionId?: number }[]>([]);
  const [regions, setRegions] = useState<{ id: number; code: string; name: string }[]>([]);
  const [staffScope, setStaffScope] = useState<StaffScopeInfo | null>(null);
  const [hotelsReady, setHotelsReady] = useState(false);
  const [hotelError, setHotelError] = useState('');
  const [hotelRevision, setHotelRevision] = useState(0);

  const [preset, setPreset] = useState<DatePresetKey>('TODAY');
  const [startDate, setStartDate] = useState<string>(initialToday);
  const [endDate, setEndDate] = useState<string>(initialToday);
  const [revision, setRevision] = useState(0);

  const [loadedLegacy, setLoadedLegacy] = useState<{
    key: string;
    kpis?: DashboardKpiResponse;
    revenue?: RevenueTrendDto[];
    occupancy?: OccupancyTrendDto[];
    errors: string[];
  }>();

  const [loadedBi, setLoadedBi] = useState<{
    key: string;
    report?: ExecutiveBiReportResponse;
    error?: string;
  }>();

  const effectiveScopeType = useMemo<'CHAIN' | 'REGION' | 'PROPERTY'>(() => {
    if (staffScope?.scopeType) return staffScope.scopeType;
    if (userRoles.includes('CHAIN_ADMIN') || userRoles.includes('CHAIN_EXECUTIVE')) return 'CHAIN';
    if (userRoles.includes('REGION_MANAGER')) return 'REGION';
    return 'PROPERTY';
  }, [staffScope, userRoles]);

  const allowedScopes = useMemo<DashboardScope[]>(() => {
    if (!hasBiAccess) return ['HOTEL'];
    if (effectiveScopeType === 'CHAIN') return ['CHAIN', 'REGION', 'HOTEL'];
    if (effectiveScopeType === 'REGION') return ['REGION', 'HOTEL'];
    return ['HOTEL'];
  }, [hasBiAccess, effectiveScopeType]);

  const visibleHotels = useMemo(() => {
    if (effectiveScopeType === 'REGION' && staffScope?.scopeEntityId) {
      const scoped = hotels.filter((h) => h.regionId === staffScope.scopeEntityId);
      return scoped.length > 0 ? scoped : hotels;
    }
    if (effectiveScopeType === 'PROPERTY' && staffScope?.scopeEntityId) {
      const scoped = hotels.filter((h) => h.id === staffScope.scopeEntityId);
      return scoped.length > 0 ? scoped : hotels;
    }
    return hotels;
  }, [hotels, effectiveScopeType, staffScope]);

  const validStart = /^\d{4}-\d{2}-\d{2}$/.test(startDate);
  const validEnd = /^\d{4}-\d{2}-\d{2}$/.test(endDate);
  const validRangeOrder = validStart && validEnd && startDate <= endDate;
  const daysSpan = validRangeOrder ? countDaysInclusive(startDate, endDate) : 0;
  const rangeTooLong = validRangeOrder && daysSpan > 366;
  const validDate = validRangeOrder && !rangeTooLong;

  // Preserve single-day HOTEL mode via /api/v1/dashboard/* for E2E & RECEPTIONIST/DEPARTMENT_MANAGER
  const useBiReportMode =
    hasBiAccess &&
    (scope === 'CHAIN' || scope === 'REGION' || preset !== 'TODAY' || startDate !== endDate);

  const canFetchScopeTarget =
    scope === 'CHAIN' ||
    (scope === 'REGION' && regionId > 0) ||
    (scope === 'HOTEL' && hotelId > 0);

  const activeKey = JSON.stringify([
    useBiReportMode ? 'BI' : 'LEGACY',
    scope,
    regionId,
    hotelId,
    startDate,
    endDate,
    hasBiAccess,
    revision,
  ]);

  const currentLegacy = !useBiReportMode && loadedLegacy?.key === activeKey ? loadedLegacy : undefined;
  const currentBi = useBiReportMode && loadedBi?.key === activeKey ? loadedBi : undefined;

  const isLoading =
    validDate &&
    canFetchScopeTarget &&
    (useBiReportMode ? !currentBi : !currentLegacy);

  const fetchDashboardData = () => setRevision((value) => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    void Promise.all([
      dashboardService.getHotels(controller.signal),
      dashboardService.getCurrentStaffScope(controller.signal),
      hasBiAccess ? dashboardService.getRegions(controller.signal) : Promise.resolve([]),
    ])
      .then(([hotelOptions, scopeInfo, regionOptions]) => {
        if (controller.signal.aborted) return;
        setHotels(hotelOptions);
        setStaffScope(scopeInfo);
        setRegions(regionOptions);

        const defaultHotel =
          scopeInfo?.scopeType === 'PROPERTY' &&
          scopeInfo.scopeEntityId &&
          hotelOptions.some((h) => h.id === scopeInfo.scopeEntityId)
            ? scopeInfo.scopeEntityId
            : scopeInfo?.scopeType === 'REGION' && scopeInfo.scopeEntityId
              ? (hotelOptions.find((h) => h.regionId === scopeInfo.scopeEntityId)?.id ??
                hotelOptions[0]?.id ??
                0)
              : (hotelOptions[0]?.id ?? 0);
        setHotelId(defaultHotel);

        const defaultRegion =
          scopeInfo?.scopeType === 'REGION' &&
          scopeInfo.scopeEntityId &&
          regionOptions.some((r) => r.id === scopeInfo.scopeEntityId)
            ? scopeInfo.scopeEntityId
            : (regionOptions[0]?.id ?? 0);
        setRegionId(defaultRegion);

        setHotelsReady(true);
        setHotelError('');
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setHotelsReady(true);
          setHotelError('Không tải được danh sách khách sạn. Vui lòng thử lại.');
        }
      });
    return () => controller.abort();
  }, [hotelRevision, hasBiAccess]);

  useEffect(() => {
    if (!validDate || !canFetchScopeTarget) return;
    const controller = new AbortController();

    if (useBiReportMode) {
      void dashboardService
        .getExecutiveReport(
          {
            scope,
            regionId: scope === 'REGION' ? regionId : undefined,
            hotelId: scope === 'HOTEL' ? hotelId : undefined,
            startDate,
            endDate,
            granularity: 'DAY',
          },
          controller.signal
        )
        .then((report) => {
          if (controller.signal.aborted) return;
          setLoadedBi({ key: activeKey, report });
        })
        .catch(() => {
          if (controller.signal.aborted) return;
          setLoadedBi({
            key: activeKey,
            error: 'Không tải được báo cáo tổng hợp theo phạm vi và khoảng thời gian đã chọn.',
          });
        });
    } else {
      const trendStart = shiftDate(endDate, -6);
      const occupancyPromise = dashboardService.getOccupancyTrends(hotelId, trendStart, endDate);
      const kpiPromise = dashboardService.getExecutiveKpis(hotelId, endDate);
      const revenuePromise = hasBiAccess
        ? dashboardService.getRevenueTrends(hotelId, trendStart, endDate)
        : Promise.resolve<RevenueTrendDto[]>([]);

      void Promise.allSettled([kpiPromise, revenuePromise, occupancyPromise]).then(
        ([kpi, revenue, occupancy]) => {
          if (controller.signal.aborted) return;
          setLoadedLegacy({
            key: activeKey,
            kpis: kpi.status === 'fulfilled' ? kpi.value : undefined,
            revenue: revenue.status === 'fulfilled' ? revenue.value : undefined,
            occupancy: occupancy.status === 'fulfilled' ? occupancy.value : undefined,
            errors: [
              kpi.status === 'rejected' ? 'chỉ số KPI' : '',
              hasBiAccess && revenue.status === 'rejected' ? 'biểu đồ doanh thu' : '',
              occupancy.status === 'rejected' ? 'biểu đồ lấp đầy' : '',
            ].filter(Boolean),
          });
        }
      );
    }

    return () => controller.abort();
  }, [
    useBiReportMode,
    scope,
    regionId,
    hotelId,
    startDate,
    endDate,
    validDate,
    canFetchScopeTarget,
    hasBiAccess,
    activeKey,
  ]);

  const applyPreset = (nextPreset: DatePresetKey) => {
    const today = getTodayVn();
    setPreset(nextPreset);
    if (nextPreset === 'TODAY') {
      setStartDate(today);
      setEndDate(today);
    } else if (nextPreset === 'LAST_7_DAYS') {
      setStartDate(shiftDate(today, -6));
      setEndDate(today);
    } else if (nextPreset === 'LAST_30_DAYS') {
      setStartDate(shiftDate(today, -29));
      setEndDate(today);
    } else if (nextPreset === 'THIS_MONTH') {
      setStartDate(getMonthStart(today));
      setEndDate(today);
    }
  };

  const handleScopeChange = (nextScope: DashboardScope) => {
    if (!allowedScopes.includes(nextScope)) return;
    setScope(nextScope);
  };

  const formatVND = (amount: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  const kpis = currentLegacy?.kpis;
  const biReport = currentBi?.report;

  const revenueTrends = useMemo(() => {
    if (useBiReportMode && biReport) {
      return biReport.trends.map((t) => ({
        date: t.date,
        roomRevenue: t.roomRevenue,
        serviceRevenue: (t.fnbRevenue || 0) + (t.otherRevenue || 0),
        totalRevenue: t.totalRevenue,
      }));
    }
    return currentLegacy?.revenue ?? [];
  }, [useBiReportMode, biReport, currentLegacy]);

  const occupancyTrends = useMemo(() => {
    if (useBiReportMode && biReport) {
      const totalRooms = biReport.summary?.totalActiveRooms ?? 0;
      return biReport.trends.map((t) => ({
        date: t.date,
        totalRooms,
        occupiedRooms: Math.round(((t.occupancyRate || 0) * totalRooms) / 100),
        occupancyRate: t.occupancyRate,
      }));
    }
    return currentLegacy?.occupancy ?? [];
  }, [useBiReportMode, biReport, currentLegacy]);

  const maxRevenue = Math.max(...revenueTrends.map((r) => r.totalRevenue), 1);
  const hasAnyRevenue = revenueTrends.some((r) => r.totalRevenue > 0);
  const hasAnyOccupancy = occupancyTrends.some((t) => t.occupancyRate > 0);

  const summaryOcc = useBiReportMode
    ? biReport?.summary?.occupancyRate
    : kpis?.occupancyRate;
  const summaryAdr = useBiReportMode
    ? biReport?.summary?.averageDailyRate
    : kpis?.averageDailyRate;
  const summaryRevPar = useBiReportMode
    ? biReport?.summary?.revPar
    : kpis?.revPar;
  const summaryTotalRevenue = useBiReportMode
    ? biReport?.summary?.totalRevenue
    : kpis?.totalRevenueToday;
  const summaryRoomRevenue = useBiReportMode
    ? biReport?.summary?.totalRoomRevenue
    : kpis?.totalRoomRevenue;
  const summaryServiceRevenue = useBiReportMode
    ? (biReport?.summary?.totalFnbRevenue ?? 0) + (biReport?.summary?.totalOtherRevenue ?? 0)
    : kpis?.totalServiceRevenue;

  const hasSummaryCardData = useBiReportMode ? Boolean(biReport?.summary) : Boolean(kpis);
  const showChartsBlock = useBiReportMode ? Boolean(biReport) : Boolean(currentLegacy);

  const isAllZeroDay =
    hasSummaryCardData &&
    (summaryTotalRevenue ?? 0) === 0 &&
    (useBiReportMode
      ? (biReport?.summary?.occupiedRoomNights ?? 0) === 0
      : (kpis?.occupiedRooms ?? 0) === 0 &&
        (kpis?.arrivalsTodayCount ?? 0) === 0 &&
        (kpis?.departuresTodayCount ?? 0) === 0);

  const activeScopeTitle = useBiReportMode
    ? biReport?.scopeName
    : kpis?.hotelName;

  const labelStep = revenueTrends.length > 14 ? Math.ceil(revenueTrends.length / 7) : 1;

  return (
    <div className="space-y-6" aria-busy={!hotelsReady || isLoading}>
      {/* Header & Bộ lọc Phạm vi / Thời gian */}
      <div className="flex flex-col gap-4">
        <div className="flex flex-col xl:flex-row justify-between items-start xl:items-center gap-4">
          <div className="min-w-0">
            <h1 className="text-2xl font-bold text-neutral-900 tracking-tight flex items-center gap-2">
              <LayoutDashboard className="w-7 h-7 text-red-600 shrink-0" />
              <span>Bảng Điều Hành Quản Trị Khách Sạn</span>
            </h1>
            <p className="text-sm text-neutral-500 mt-1">
              {hasBiAccess
                ? 'Tổng quan hiệu suất kinh doanh và các chỉ số vận hành theo cơ sở, vùng hoặc toàn chuỗi'
                : 'Theo dõi công suất buồng phòng và luồng khách lưu trú tại cơ sở trong ngày'}
            </p>
          </div>

          {/* Bộ lọc thực thể & ngày */}
          <div className="flex flex-wrap xl:flex-nowrap items-center gap-2.5 shrink-0 w-full xl:w-auto">
            {scope === 'HOTEL' && (
              <div className="w-full sm:w-56 shrink-0">
                <Select<number>
                  value={hotelId}
                  onChange={(val) => setHotelId(Number(val))}
                  options={visibleHotels.map((hotel) => ({ value: hotel.id, label: hotel.name }))}
                  disabled={
                    !hotelsReady ||
                    !!hotelError ||
                    visibleHotels.length === 0 ||
                    effectiveScopeType === 'PROPERTY'
                  }
                  placeholder="Chọn khách sạn"
                  size="md"
                />
              </div>
            )}

            {scope === 'REGION' && (
              <div className="w-full sm:w-56 shrink-0">
                <Select<number>
                  value={regionId}
                  onChange={(val) => setRegionId(Number(val))}
                  options={regions.map((region) => ({ value: region.id, label: region.name }))}
                  disabled={!hotelsReady || regions.length === 0 || effectiveScopeType === 'REGION'}
                  placeholder="Chọn vùng quản lý"
                  size="md"
                />
              </div>
            )}

            {scope === 'CHAIN' && (
              <div className="h-11 px-3.5 rounded-xl border border-neutral-200 bg-neutral-50 flex items-center gap-2 text-xs font-semibold text-neutral-800 whitespace-nowrap shrink-0">
                <Globe2 className="w-4 h-4 text-red-600 shrink-0" />
                <span>Toàn chuỗi ({hotels.length} cơ sở)</span>
              </div>
            )}

            {!useBiReportMode ? (
              <div className="w-full sm:w-42 shrink-0">
                <Input
                  type="date"
                  aria-label="Ngày báo cáo"
                  value={endDate}
                  onChange={(e) => {
                    const next = e.target.value;
                    setPreset('TODAY');
                    setStartDate(next);
                    setEndDate(next);
                  }}
                  className="h-11"
                />
              </div>
            ) : (
              <>
                <div className="w-full sm:w-40 shrink-0">
                  <Input
                    type="date"
                    aria-label="Từ ngày"
                    value={startDate}
                    onChange={(e) => {
                      setPreset('CUSTOM');
                      setStartDate(e.target.value);
                    }}
                    className="h-11"
                  />
                </div>
                <span className="hidden sm:inline text-xs font-medium text-neutral-400">–</span>
                <div className="w-full sm:w-40 shrink-0">
                  <Input
                    type="date"
                    aria-label="Đến ngày"
                    value={endDate}
                    onChange={(e) => {
                      setPreset('CUSTOM');
                      setEndDate(e.target.value);
                    }}
                    className="h-11"
                  />
                </div>
              </>
            )}

            <Button
              variant="secondary"
              onClick={fetchDashboardData}
              disabled={isLoading || !canFetchScopeTarget || !validDate}
              className="h-11 px-4 flex items-center justify-center gap-1.5 text-xs whitespace-nowrap shrink-0"
            >
              <RefreshCw
                className={`w-4 h-4 shrink-0 ${isLoading ? 'animate-spin text-red-600' : ''}`}
              />
              <span>{isLoading ? 'Đang tải...' : 'Làm mới'}</span>
            </Button>
          </div>
        </div>

        {/* Hàng tab Phạm vi & Chọn nhanh Khoảng thời gian (chỉ hiện với nhóm BI) */}
        {hasBiAccess && (
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-neutral-200 bg-white px-4 py-2.5 shadow-2xs">
            <div className="flex flex-wrap items-center gap-1.5" role="tablist" aria-label="Phạm vi báo cáo">
              <span className="text-xs font-semibold text-neutral-500 mr-1.5">Phạm vi:</span>
              {allowedScopes.includes('CHAIN') && (
                <button
                  type="button"
                  role="tab"
                  aria-selected={scope === 'CHAIN'}
                  onClick={() => handleScopeChange('CHAIN')}
                  className={`h-8 px-3 rounded-xl text-xs font-semibold inline-flex items-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap ${
                    scope === 'CHAIN'
                      ? 'bg-red-600 text-white'
                      : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
                  }`}
                >
                  <Globe2 className="w-3.5 h-3.5" />
                  <span>Toàn chuỗi</span>
                </button>
              )}
              {allowedScopes.includes('REGION') && (
                <button
                  type="button"
                  role="tab"
                  aria-selected={scope === 'REGION'}
                  onClick={() => handleScopeChange('REGION')}
                  className={`h-8 px-3 rounded-xl text-xs font-semibold inline-flex items-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap ${
                    scope === 'REGION'
                      ? 'bg-red-600 text-white'
                      : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
                  }`}
                >
                  <MapPin className="w-3.5 h-3.5" />
                  <span>Theo vùng</span>
                </button>
              )}
              <button
                type="button"
                role="tab"
                aria-selected={scope === 'HOTEL'}
                onClick={() => handleScopeChange('HOTEL')}
                className={`h-8 px-3 rounded-xl text-xs font-semibold inline-flex items-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap ${
                  scope === 'HOTEL'
                    ? 'bg-red-600 text-white'
                    : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
                }`}
              >
                <Building2 className="w-3.5 h-3.5" />
                <span>Theo cơ sở</span>
              </button>
            </div>

            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-xs font-semibold text-neutral-500 mr-1.5">Thời gian:</span>
              {(
                [
                  { id: 'TODAY', label: 'Hôm nay' },
                  { id: 'LAST_7_DAYS', label: '7 ngày qua' },
                  { id: 'LAST_30_DAYS', label: '30 ngày qua' },
                  { id: 'THIS_MONTH', label: 'Tháng này' },
                  { id: 'CUSTOM', label: 'Tuỳ chọn' },
                ] as { id: DatePresetKey; label: string }[]
              ).map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => applyPreset(item.id)}
                  className={`h-8 px-3 rounded-xl text-xs font-semibold transition-colors cursor-pointer whitespace-nowrap ${
                    preset === item.id
                      ? 'bg-neutral-900 text-white'
                      : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
                  }`}
                >
                  {item.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Trạng thái tải và cảnh báo hợp lệ */}
      {!hotelsReady && <p role="status">Đang tải danh sách khách sạn…</p>}
      {hotelError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 flex items-center gap-3">
          <span>{hotelError}</span>
          <Button onClick={() => setHotelRevision((v) => v + 1)}>Thử lại</Button>
        </div>
      )}
      {hotelsReady && !hotelError && visibleHotels.length === 0 && scope === 'HOTEL' && (
        <p role="status">Chưa có khách sạn trong phạm vi truy cập.</p>
      )}
      {isLoading && <p role="status">Đang tải dữ liệu bảng điều hành…</p>}
      {(!validStart || !validEnd) && (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          Vui lòng chọn ngày báo cáo hợp lệ.
        </p>
      )}
      {validStart && validEnd && !validRangeOrder && (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          Ngày bắt đầu không được sau ngày kết thúc.
        </p>
      )}
      {rangeTooLong && (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          Khoảng thời gian báo cáo tối đa 366 ngày. Vui lòng thu hẹp bộ lọc.
        </p>
      )}
      {!!currentLegacy?.errors.length && (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          Không tải được {currentLegacy.errors.join(', ')}. Nhấn Làm mới để thử lại.
        </p>
      )}
      {currentBi?.error && (
        <p role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {currentBi.error}
        </p>
      )}

      {useBiReportMode && biReport?.isProvisional && biReport.provisionalNotice && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-800 flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
          <span>{biReport.provisionalNotice}</span>
        </div>
      )}

      {isAllZeroDay && !isLoading && (
        <div className="rounded-xl border border-neutral-200 bg-neutral-50 px-4 py-3 text-xs text-neutral-600">
          Chưa phát sinh doanh thu hoặc lượt lưu trú tại{' '}
          <span className="font-semibold text-neutral-900">{activeScopeTitle || 'phạm vi đã chọn'}</span> trong{' '}
          {startDate === endDate ? (
            <>ngày <span className="font-semibold text-neutral-900">{endDate.split('-').reverse().join('/')}</span></>
          ) : (
            <>
              khoảng <span className="font-semibold text-neutral-900">{startDate.split('-').reverse().join('/')}</span> –{' '}
              <span className="font-semibold text-neutral-900">{endDate.split('-').reverse().join('/')}</span>
            </>
          )}
          . Bạn có thể chuyển phạm vi hoặc khoảng thời gian ở thanh bộ lọc phía trên.
        </div>
      )}

      {/* Thẻ KPI chính */}
      {hasSummaryCardData && (
        <>
          <div className={`grid grid-cols-1 sm:grid-cols-2 ${hasBiAccess ? 'lg:grid-cols-4' : 'lg:grid-cols-2'} gap-4`}>
            {/* OCC */}
            <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs hover:border-red-300 transition-all">
              <div className="flex justify-between items-start gap-2">
                <div className="text-xs font-bold text-neutral-500 uppercase tracking-wider flex items-center gap-1.5">
                  <Percent className="w-4 h-4 text-red-600 shrink-0" />
                  <span>Tỷ Lệ Lấp Đầy Phòng</span>
                </div>
              </div>
              <div className="text-3xl font-extrabold text-neutral-900 mt-3">
                {summaryOcc ?? 0}%
              </div>
              <div className="mt-3">
                <div className="w-full bg-neutral-100 rounded-full h-2 overflow-hidden">
                  <div
                    className="bg-red-600 h-2 rounded-full transition-all duration-500"
                    style={{ width: `${Math.min(100, summaryOcc ?? 0)}%` }}
                  />
                </div>
                {useBiReportMode ? (
                  <div className="flex justify-between text-xs text-neutral-500 mt-1.5">
                    <span>Đêm phòng bán: {biReport?.summary?.occupiedRoomNights ?? 0}</span>
                    <span>Tổng: {biReport?.summary?.totalActiveRooms ?? 0} phòng</span>
                  </div>
                ) : (
                  <div className="flex justify-between text-xs text-neutral-500 mt-1.5">
                    <span>Đang ở: {kpis?.occupiedRooms ?? 0} phòng</span>
                    <span>Tổng: {kpis?.totalActiveRooms ?? 0} phòng</span>
                  </div>
                )}
              </div>
            </div>

            {/* Tình trạng phòng cho Lễ tân / Trưởng bộ phận (thay thế thẻ tài chính nhạy cảm) */}
            {!hasBiAccess && kpis && (
              <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs">
                <div className="text-xs font-bold text-neutral-500 uppercase tracking-wider flex items-center gap-1.5">
                  <Building2 className="w-4 h-4 text-neutral-700 shrink-0" />
                  <span>Tình Trạng Phòng Vận Hành</span>
                </div>
                <div className="grid grid-cols-3 gap-3 mt-4 text-center">
                  <div className="rounded-xl bg-emerald-50 p-3">
                    <div className="text-xl font-extrabold text-emerald-700">{kpis.availableRooms ?? 0}</div>
                    <div className="text-[11px] font-medium text-emerald-700 mt-0.5">Sẵn sàng</div>
                  </div>
                  <div className="rounded-xl bg-red-50 p-3">
                    <div className="text-xl font-extrabold text-red-700">{kpis.occupiedRooms ?? 0}</div>
                    <div className="text-[11px] font-medium text-red-700 mt-0.5">Đang có khách</div>
                  </div>
                  <div className="rounded-xl bg-amber-50 p-3">
                    <div className="text-xl font-extrabold text-amber-700">{kpis.outOfServiceRooms ?? 0}</div>
                    <div className="text-[11px] font-medium text-amber-700 mt-0.5">Dọn / Bảo trì</div>
                  </div>
                </div>
              </div>
            )}

            {/* ADR, RevPAR, Tổng Doanh Thu (chỉ nhóm BI) */}
            {hasBiAccess && (
              <>
                <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs hover:border-red-300 transition-all">
                  <div className="flex justify-between items-start gap-2">
                    <div className="text-xs font-bold text-neutral-500 uppercase tracking-wider flex items-center gap-1.5">
                      <TrendingUp className="w-4 h-4 text-blue-600 shrink-0" />
                      <span>Giá Phòng Bình Quân</span>
                    </div>
                    <span className="text-[11px] font-semibold px-2 py-0.5 bg-blue-50 text-blue-700 rounded-full whitespace-nowrap shrink-0">
                      Giá bình quân
                    </span>
                  </div>
                  <div className="text-2xl font-extrabold text-neutral-900 mt-3">
                    {formatVND(summaryAdr ?? 0)}
                  </div>
                  <p className="text-xs text-neutral-500 mt-2">
                    Doanh thu phòng trung bình trên mỗi đêm phòng có khách ở
                  </p>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs hover:border-red-300 transition-all">
                  <div className="flex justify-between items-start gap-2">
                    <div className="text-xs font-bold text-neutral-500 uppercase tracking-wider flex items-center gap-1.5">
                      <DollarSign className="w-4 h-4 text-purple-600 shrink-0" />
                      <span>Doanh Thu / Phòng Trống</span>
                    </div>
                    <span className="text-[11px] font-semibold px-2 py-0.5 bg-purple-50 text-purple-700 rounded-full whitespace-nowrap shrink-0">
                      Hiệu suất phòng
                    </span>
                  </div>
                  <div className="text-2xl font-extrabold text-neutral-900 mt-3">
                    {formatVND(summaryRevPar ?? 0)}
                  </div>
                  <p className="text-xs text-neutral-500 mt-2">
                    Hiệu suất doanh thu tính trên toàn bộ số phòng khả dụng
                  </p>
                </div>

                <div className="bg-white p-5 rounded-2xl border-2 border-red-500 shadow-xs bg-red-50/10 hover:shadow-md transition-all">
                  <div className="flex justify-between items-start gap-2">
                    <div className="text-xs font-bold text-red-600 uppercase tracking-wider flex items-center gap-1.5">
                      <Sparkles className="w-4 h-4 text-red-600 shrink-0" />
                      <span>{useBiReportMode ? 'Tổng Doanh Thu Kỳ' : 'Tổng Doanh Thu Ngày'}</span>
                    </div>
                    <span className="text-xs font-bold px-2 py-0.5 bg-red-600 text-white rounded-full whitespace-nowrap shrink-0">
                      {startDate === endDate
                        ? endDate.split('-').reverse().join('/')
                        : `${daysSpan} ngày`}
                    </span>
                  </div>
                  <div className="text-2xl font-extrabold text-red-600 mt-3">
                    {formatVND(summaryTotalRevenue ?? 0)}
                  </div>
                  <div className="mt-2 text-xs text-neutral-600 space-y-0.5">
                    <div className="flex justify-between">
                      <span>Tiền phòng:</span>
                      <span className="font-semibold">{formatVND(summaryRoomRevenue ?? 0)}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Dịch vụ & Ẩm thực:</span>
                      <span className="font-semibold">{formatVND(summaryServiceRevenue ?? 0)}</span>
                    </div>
                  </div>
                </div>
              </>
            )}
          </div>

          {/* Luồng vận hành khách trong ngày (chế độ Cơ sở theo ngày) */}
          {!useBiReportMode && kpis && (
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div className="bg-white p-4.5 rounded-2xl border border-neutral-200 shadow-xs flex items-center gap-4">
                <div className="w-12 h-12 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center shrink-0">
                  <UserCheck className="w-6 h-6" />
                </div>
                <div>
                  <div className="text-xs font-semibold text-neutral-500 uppercase">Khách Đến Hôm Nay</div>
                  <div className="text-2xl font-bold text-neutral-900 mt-0.5">
                    {kpis.arrivalsTodayCount ?? 0}{' '}
                    <span className="text-xs font-normal text-neutral-500">lượt nhận phòng</span>
                  </div>
                </div>
              </div>

              <div className="bg-white p-4.5 rounded-2xl border border-neutral-200 shadow-xs flex items-center gap-4">
                <div className="w-12 h-12 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
                  <LogOut className="w-6 h-6" />
                </div>
                <div>
                  <div className="text-xs font-semibold text-neutral-500 uppercase">Khách Rời Hôm Nay</div>
                  <div className="text-2xl font-bold text-neutral-900 mt-0.5">
                    {kpis.departuresTodayCount ?? 0}{' '}
                    <span className="text-xs font-normal text-neutral-500">lượt trả phòng</span>
                  </div>
                </div>
              </div>

              <div className="bg-white p-4.5 rounded-2xl border border-neutral-200 shadow-xs flex items-center gap-4">
                <div className="w-12 h-12 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center shrink-0">
                  <Users className="w-6 h-6" />
                </div>
                <div>
                  <div className="text-xs font-semibold text-neutral-500 uppercase">Khách Đang Lưu Trú</div>
                  <div className="text-2xl font-bold text-neutral-900 mt-0.5">
                    {kpis.inHouseGuestsCount ?? 0}{' '}
                    <span className="text-xs font-normal text-neutral-500">khách đang ở</span>
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* Phân tách Bộ phận & Phân khúc (chế độ BI tổng hợp) */}
          {useBiReportMode && biReport && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              {biReport.departmentRevenue && (
                <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs space-y-3">
                  <h2 className="text-sm font-bold text-neutral-900 uppercase tracking-wide">
                    Cơ cấu Doanh thu Theo Bộ phận
                  </h2>
                  <div className="grid grid-cols-3 gap-3 text-xs">
                    <div className="rounded-xl bg-neutral-50 p-3 border border-neutral-100">
                      <div className="text-neutral-500">Buồng phòng</div>
                      <div className="text-sm font-bold text-neutral-900 mt-1">
                        {formatVND(biReport.departmentRevenue.roomRevenue)}
                      </div>
                      <div className="text-[11px] font-semibold text-red-600 mt-0.5">
                        {biReport.departmentRevenue.roomPercentage ?? 0}%
                      </div>
                    </div>
                    <div className="rounded-xl bg-neutral-50 p-3 border border-neutral-100">
                      <div className="text-neutral-500">Ẩm thực & Tiệc</div>
                      <div className="text-sm font-bold text-neutral-900 mt-1">
                        {formatVND(biReport.departmentRevenue.totalFnbRevenue)}
                      </div>
                      <div className="text-[11px] font-semibold text-purple-600 mt-0.5">
                        {biReport.departmentRevenue.fnbPercentage ?? 0}%
                      </div>
                    </div>
                    <div className="rounded-xl bg-neutral-50 p-3 border border-neutral-100">
                      <div className="text-neutral-500">Dịch vụ khác</div>
                      <div className="text-sm font-bold text-neutral-900 mt-1">
                        {formatVND(biReport.departmentRevenue.totalOtherRevenue)}
                      </div>
                      <div className="text-[11px] font-semibold text-neutral-600 mt-0.5">
                        {biReport.departmentRevenue.otherPercentage ?? 0}%
                      </div>
                    </div>
                  </div>
                </div>
              )}

              {biReport.segmentRevenue && (
                <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs space-y-3">
                  <h2 className="text-sm font-bold text-neutral-900 uppercase tracking-wide">
                    Cơ cấu Phân khúc Khách hàng
                  </h2>
                  <div className="grid grid-cols-2 gap-3 text-xs">
                    <div className="rounded-xl bg-neutral-50 p-3 border border-neutral-100">
                      <div className="text-neutral-500">Khách lẻ</div>
                      <div className="text-sm font-bold text-neutral-900 mt-1">
                        {formatVND(biReport.segmentRevenue.fitRevenue)}
                      </div>
                      <div className="text-[11px] text-neutral-600 mt-0.5">
                        {biReport.segmentRevenue.fitRoomNights ?? 0} đêm phòng ({biReport.segmentRevenue.fitSharePercentage ?? 0}%)
                      </div>
                    </div>
                    <div className="rounded-xl bg-neutral-50 p-3 border border-neutral-100">
                      <div className="text-neutral-500">Khách đoàn & Doanh nghiệp</div>
                      <div className="text-sm font-bold text-neutral-900 mt-1">
                        {formatVND(biReport.segmentRevenue.gitRevenue)}
                      </div>
                      <div className="text-[11px] text-neutral-600 mt-0.5">
                        {biReport.segmentRevenue.gitRoomNights ?? 0} đêm phòng ({biReport.segmentRevenue.gitSharePercentage ?? 0}%)
                      </div>
                    </div>
                  </div>
                </div>
              )}
            </div>
          )}
        </>
      )}

      {/* Biểu đồ xu hướng */}
      {showChartsBlock && (
        <>
          <div className={`grid grid-cols-1 ${hasBiAccess ? 'lg:grid-cols-2' : ''} gap-6`}>
            {hasBiAccess && (
              <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs space-y-4">
                <div className="flex justify-between items-center gap-2">
                  <div>
                    <h2 className="text-base font-bold text-neutral-900">
                      Xu hướng Doanh thu {useBiReportMode ? `${daysSpan} ngày` : '7 ngày qua'}
                    </h2>
                    <p className="text-xs text-neutral-500">Phân rã tiền phòng và dịch vụ ẩm thực/buồng</p>
                  </div>
                  <div className="flex items-center gap-3 text-xs shrink-0">
                    <span className="flex items-center gap-1 text-red-600 font-medium">
                      <span className="w-2.5 h-2.5 bg-red-600 rounded-sm" /> Tiền phòng
                    </span>
                    <span className="flex items-center gap-1 text-purple-600 font-medium">
                      <span className="w-2.5 h-2.5 bg-purple-500 rounded-sm" /> Dịch vụ
                    </span>
                  </div>
                </div>

                <div className="relative pt-6 h-64 flex items-end gap-1.5 justify-between border-b border-neutral-200 pb-2">
                  {revenueTrends.length > 0 && !hasAnyRevenue && (
                    <div className="pointer-events-none absolute inset-0 flex items-center justify-center pb-6">
                      <span className="rounded-lg bg-neutral-50 px-3 py-1.5 text-xs text-neutral-500 border border-neutral-200">
                        Chưa phát sinh doanh thu trong khoảng ngày đã chọn
                      </span>
                    </div>
                  )}
                  {revenueTrends.map((t, index) => {
                    const heightPct = Math.max(0, Math.round((t.totalRevenue / maxRevenue) * 100));
                    const roomPct = t.totalRevenue > 0 ? (t.roomRevenue / t.totalRevenue) * 100 : 100;
                    const showDateLabel = index % labelStep === 0 || index === revenueTrends.length - 1;

                    return (
                      <div key={t.date} className="flex-1 min-w-0 flex flex-col items-center gap-1 h-full justify-end group relative">
                        <div className="pointer-events-none absolute -top-1 z-10 rounded bg-neutral-900 px-2 py-0.5 text-[10px] font-bold text-white opacity-0 group-hover:opacity-100 transition-opacity whitespace-nowrap">
                          {t.date.split('-').slice(1).join('/')}: {formatVND(t.totalRevenue)}
                        </div>
                        <div
                          className={`w-full max-w-[40px] rounded-t-lg overflow-hidden flex flex-col justify-end transition-all duration-300 group-hover:opacity-90 shadow-2xs ${t.totalRevenue === 0 ? 'min-h-[2px] bg-neutral-200' : ''}`}
                          style={{ height: `${heightPct}%` }}
                        >
                          {t.totalRevenue > 0 && (
                            <>
                              <div className="bg-purple-500 w-full" style={{ height: `${100 - roomPct}%` }} />
                              <div className="bg-red-600 w-full" style={{ height: `${roomPct}%` }} />
                            </>
                          )}
                        </div>
                        <div className="text-[11px] text-neutral-500 font-medium mt-1 h-4 truncate max-w-[50px]">
                          {showDateLabel ? t.date.split('-').slice(1).join('/') : ''}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs space-y-4">
              <div className="flex justify-between items-center">
                <div>
                  <h2 className="text-base font-bold text-neutral-900">
                    Xu hướng Tỷ lệ Lấp đầy {useBiReportMode ? `${daysSpan} ngày` : '7 ngày qua'}
                  </h2>
                  <p className="text-xs text-neutral-500">Mức độ sử dụng buồng phòng theo ngày</p>
                </div>
              </div>

              <div className="relative pt-6 h-64 flex items-end gap-1.5 justify-between border-b border-neutral-200 pb-2">
                {occupancyTrends.length > 0 && !hasAnyOccupancy && (
                  <div className="pointer-events-none absolute inset-0 flex items-center justify-center pb-6">
                    <span className="rounded-lg bg-neutral-50 px-3 py-1.5 text-xs text-neutral-500 border border-neutral-200">
                      Chưa ghi nhận phòng có khách trong khoảng ngày đã chọn
                    </span>
                  </div>
                )}
                {occupancyTrends.map((t, index) => {
                  const occ = Math.min(100, Math.max(0, t.occupancyRate));
                  const showDateLabel = index % labelStep === 0 || index === occupancyTrends.length - 1;

                  return (
                    <div key={t.date} className="flex-1 min-w-0 flex flex-col items-center gap-1 h-full justify-end group relative">
                      <div className="pointer-events-none absolute -top-1 z-10 rounded bg-neutral-900 px-2 py-0.5 text-[10px] font-bold text-white opacity-0 group-hover:opacity-100 transition-opacity whitespace-nowrap">
                        {t.date.split('-').slice(1).join('/')}: {t.occupancyRate}%
                      </div>
                      <div
                        className={`w-full max-w-[36px] rounded-t-lg transition-all duration-300 shadow-2xs ${occ === 0 ? 'min-h-[2px] bg-neutral-200' : 'bg-neutral-900 group-hover:bg-red-600'}`}
                        style={{ height: `${occ}%` }}
                      />
                      <div className="text-[11px] text-neutral-500 font-medium mt-1 h-4 truncate max-w-[50px]">
                        {showDateLabel ? t.date.split('-').slice(1).join('/') : ''}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>

          {!useBiReportMode && hasBiAccess && currentLegacy?.revenue?.length === 0 && (
            <p>Chưa có dữ liệu xu hướng doanh thu trong khoảng ngày đã chọn.</p>
          )}
          {!useBiReportMode && currentLegacy?.occupancy?.length === 0 && (
            <p>Chưa có dữ liệu xu hướng lấp đầy trong khoảng ngày đã chọn.</p>
          )}
        </>
      )}

      {/* Bảng So sánh Hiệu suất theo Vùng (chỉ hiện khi xem Toàn chuỗi) */}
      {useBiReportMode && scope === 'CHAIN' && biReport && biReport.regionBreakdowns.length > 0 && (
        <div className="bg-white rounded-2xl border border-neutral-200 shadow-xs overflow-hidden">
          <div className="px-5 py-4 border-b border-neutral-200 flex items-center justify-between">
            <div>
              <h2 className="text-base font-bold text-neutral-900">Hiệu suất Kinh doanh Theo Vùng</h2>
              <p className="text-xs text-neutral-500">Nhấn vào một vùng để xem chi tiết từng cơ sở trong vùng đó</p>
            </div>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-neutral-50 text-xs font-bold text-neutral-600 uppercase">
                <tr>
                  <th className="px-4 py-3">Khu vực / Vùng</th>
                  <th className="px-4 py-3 text-right">Số cơ sở</th>
                  <th className="px-4 py-3 text-right">Tỷ lệ lấp đầy</th>
                  <th className="px-4 py-3 text-right">Giá bình quân</th>
                  <th className="px-4 py-3 text-right">DT / Phòng trống</th>
                  <th className="px-4 py-3 text-right">Tổng doanh thu</th>
                  <th className="px-4 py-3 text-right">Đóng góp</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {biReport.regionBreakdowns.map((reg) => (
                  <tr
                    key={reg.regionId}
                    onClick={() => {
                      setRegionId(reg.regionId);
                      setScope('REGION');
                    }}
                    className="hover:bg-neutral-50 cursor-pointer transition-colors"
                  >
                    <td className="px-4 py-3 font-semibold text-neutral-900">{reg.regionName}</td>
                    <td className="px-4 py-3 text-right text-neutral-700">{reg.hotelCount ?? '-'}</td>
                    <td className="px-4 py-3 text-right font-semibold text-neutral-900">{reg.occupancyRate}%</td>
                    <td className="px-4 py-3 text-right text-neutral-700">{formatVND(reg.averageDailyRate)}</td>
                    <td className="px-4 py-3 text-right text-neutral-700">{formatVND(reg.revPar)}</td>
                    <td className="px-4 py-3 text-right font-bold text-red-600">{formatVND(reg.totalRevenue)}</td>
                    <td className="px-4 py-3 text-right font-semibold text-neutral-700">{reg.contributePercentage}%</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Bảng Xếp hạng & Hiệu suất từng Cơ sở (hiện khi xem Toàn chuỗi hoặc Theo vùng) */}
      {useBiReportMode &&
        (scope === 'CHAIN' || scope === 'REGION') &&
        biReport &&
        biReport.hotelBreakdowns.length > 0 && (
          <div className="bg-white rounded-2xl border border-neutral-200 shadow-xs overflow-hidden">
            <div className="px-5 py-4 border-b border-neutral-200 flex items-center justify-between">
              <div>
                <h2 className="text-base font-bold text-neutral-900">Xếp hạng Hiệu suất Cơ sở</h2>
                <p className="text-xs text-neutral-500">Nhấn vào một khách sạn để khoan xuống xem chi tiết cơ sở đó</p>
              </div>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-neutral-50 text-xs font-bold text-neutral-600 uppercase">
                  <tr>
                    <th className="px-4 py-3">Hạng</th>
                    <th className="px-4 py-3">Khách sạn</th>
                    <th className="px-4 py-3">Vùng</th>
                    <th className="px-4 py-3 text-right">Tỷ lệ lấp đầy</th>
                    <th className="px-4 py-3 text-right">Tiền phòng</th>
                    <th className="px-4 py-3 text-right">Dịch vụ & F&B</th>
                    <th className="px-4 py-3 text-right">Tổng doanh thu</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {biReport.hotelBreakdowns.map((hotel) => (
                    <tr
                      key={hotel.hotelId}
                      onClick={() => {
                        setHotelId(hotel.hotelId);
                        setScope('HOTEL');
                      }}
                      className="hover:bg-neutral-50 cursor-pointer transition-colors"
                    >
                      <td className="px-4 py-3 font-bold text-neutral-900">#{hotel.rank}</td>
                      <td className="px-4 py-3 font-semibold text-neutral-900">{hotel.hotelName}</td>
                      <td className="px-4 py-3 text-neutral-600">{hotel.regionName || '-'}</td>
                      <td className="px-4 py-3 text-right font-semibold text-neutral-900">{hotel.occupancyRate}%</td>
                      <td className="px-4 py-3 text-right text-neutral-700">{formatVND(hotel.roomRevenue)}</td>
                      <td className="px-4 py-3 text-right text-neutral-700">{formatVND(hotel.fnbRevenue)}</td>
                      <td className="px-4 py-3 text-right font-bold text-red-600">{formatVND(hotel.totalRevenue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
    </div>
  );
};

export default ManagementDashboard;
