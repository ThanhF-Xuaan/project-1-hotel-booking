import React, { useState, useEffect, useCallback } from 'react';
import {
  Moon,
  AlertOctagon,
  CheckCircle2,
  Calendar,
  Building2,
  BedDouble,
  DollarSign,
  Utensils,
  PlayCircle,
  FileText,
} from 'lucide-react';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import Select from '../../../core/components/ui/Select';
import { ConfirmModal } from '../../../core/components/ui/Modal';
import { operationService } from '../services/operation.service';
import type { NightAuditResponse } from '../types/operation.types';
import hotelService from '../../organization/services/hotel.service';
import type { HotelDto } from '../../organization/types/organization.types';

const toLocalDateInputValue = (d: Date): string => {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

const extractApiErrorMessage = (err: unknown, fallback: string): string => {
  if (typeof err === 'object' && err !== null) {
    const axiosErr = err as { response?: { data?: { message?: string }; status?: number }; message?: string };
    if (axiosErr.response?.data?.message) return axiosErr.response.data.message;
    if (axiosErr.response?.status === 403) {
      return 'Bạn không có quyền thực hiện Đóng ngày (yêu cầu FINANCE, PROPERTY_MANAGER hoặc CHAIN_ADMIN).';
    }
    if (axiosErr.message) return axiosErr.message;
  }
  return fallback;
};

export const NightAuditPage: React.FC = () => {
  const [hotels, setHotels] = useState<HotelDto[]>([]);
  const [isLoadingHotels, setIsLoadingHotels] = useState(true);
  const [hotelId, setHotelId] = useState<number>(0);
  const [auditDate, setAuditDate] = useState<string>(() => toLocalDateInputValue(new Date()));
  const [auditSummary, setAuditSummary] = useState<NightAuditResponse | null>(null);
  const [isLoadingSummary, setIsLoadingSummary] = useState(false);
  const [isExecuting, setIsExecuting] = useState(false);
  const [isConfirmModalOpen, setIsConfirmModalOpen] = useState(false);
  const [executionResult, setExecutionResult] = useState<NightAuditResponse | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const res = await hotelService.filter({ page: 0, pageSize: 100, status: 'ACTIVE' });
        if (cancelled) return;
        const list = res.result?.content || [];
        setHotels(list);
        if (list.length > 0) {
          setHotelId((prev) => (prev > 0 ? prev : list[0].id));
        }
      } catch (err) {
        if (!cancelled) {
          setErrorMessage(extractApiErrorMessage(err, 'Không thể tải danh sách khách sạn cơ sở.'));
        }
      } finally {
        if (!cancelled) {
          setIsLoadingHotels(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const fetchSummary = useCallback(async () => {
    if (!hotelId || !auditDate) return;
    setIsLoadingSummary(true);
    setExecutionResult(null);
    setErrorMessage(null);
    try {
      const data = await operationService.getAuditSummary(hotelId, auditDate);
      setAuditSummary(data);
    } catch (err) {
      console.error('Failed to load night audit summary:', err);
      setAuditSummary(null);
      setErrorMessage(extractApiErrorMessage(err, 'Không thể tải số liệu kiểm toán đêm.'));
    } finally {
      setIsLoadingSummary(false);
    }
  }, [hotelId, auditDate]);

  useEffect(() => {
    if (!hotelId || !auditDate) return;
    const timer = setTimeout(() => {
      void fetchSummary();
    }, 0);
    return () => clearTimeout(timer);
  }, [fetchSummary, hotelId, auditDate]);

  const handleExecuteNightAudit = async () => {
    if (!hotelId || !auditDate) return;
    setIsExecuting(true);
    setErrorMessage(null);
    try {
      const result = await operationService.executeNightAudit({
        hotelId,
        auditDate,
      });
      setExecutionResult(result);
      setAuditSummary(result);
      setIsConfirmModalOpen(false);
    } catch (err) {
      console.error('Execute night audit failed:', err);
      setErrorMessage(
        extractApiErrorMessage(err, 'Thực hiện Đóng Ngày (Night Audit) thất bại. Vui lòng thử lại.')
      );
      setIsConfirmModalOpen(false);
    } finally {
      setIsExecuting(false);
    }
  };

  const isCompletedForDate = auditSummary?.status === 'COMPLETED';
  const hotelOptions = hotels.map((h) => ({ value: h.id, label: h.name }));

  const formatVND = (amount: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  return (
    <div className="space-y-6 max-w-5xl mx-auto">
      {/* Header */}
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4">
        <div>
          <h1 className="text-2xl font-bold text-neutral-900 tracking-tight flex items-center gap-2">
            <Moon className="w-7 h-7 text-red-600" />
            Quy trình Đóng Ngày & Đối Soát Đêm (Night Audit)
          </h1>
          <p className="text-sm text-neutral-500 mt-1">
            Quy trình kết sổ cuối ngày, tự động xử lý đơn No-show và chốt doanh thu kế toán
          </p>
        </div>
      </div>

      {/* Date & Hotel Selector */}
      <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs flex flex-wrap items-center gap-4">
        <div className="w-64">
          <label className="block text-xs font-semibold text-neutral-700 mb-1 flex items-center gap-1.5">
            <Building2 className="w-3.5 h-3.5 text-neutral-500" />
            Khách sạn cơ sở
          </label>
          <Select<number>
            value={hotelId}
            onChange={(val) => setHotelId(Number(val))}
            options={
              hotelOptions.length > 0
                ? hotelOptions
                : [{ value: 0, label: isLoadingHotels ? 'Đang tải khách sạn...' : 'Chưa có khách sạn' }]
            }
            disabled={isLoadingHotels || hotelOptions.length === 0}
            size="lg"
          />
        </div>

        <div className="w-56">
          <Input
            label="Ngày đối soát (Audit Date)"
            type="date"
            value={auditDate}
            max={toLocalDateInputValue(new Date())}
            onChange={(e) => setAuditDate(e.target.value)}
            leftIcon={<Calendar className="w-4 h-4 text-neutral-400" />}
          />
        </div>

        <div className="flex items-end gap-3 pt-5">
          <Button
            variant="secondary"
            onClick={fetchSummary}
            disabled={isLoadingSummary || !hotelId}
            className="h-12"
          >
            {isLoadingSummary ? 'Đang tính toán...' : 'Xem trước số liệu'}
          </Button>
          {auditSummary && (
            <span
              className={`h-12 px-3.5 rounded-xl border text-xs font-bold inline-flex items-center ${
                isCompletedForDate
                  ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                  : 'bg-amber-50 text-amber-800 border-amber-200'
              }`}
            >
              {isCompletedForDate ? 'Đã chốt sổ (COMPLETED)' : 'Chờ chốt sổ (PREVIEW)'}
            </span>
          )}
        </div>
      </div>

      {/* API / Validation Error Banner */}
      {errorMessage && (
        <div
          role="alert"
          className="p-4 bg-red-50 border border-red-300 rounded-2xl text-red-900 shadow-xs flex items-start gap-2.5 text-sm"
        >
          <AlertOctagon className="w-5 h-5 text-red-600 shrink-0 mt-0.5" />
          <div>
            <div className="font-bold text-red-800">Không thể hoàn tất thao tác Night Audit</div>
            <div className="mt-0.5">{errorMessage}</div>
          </div>
        </div>
      )}

      {/* Success Notification upon execution */}
      {executionResult && (
        <div className="p-5 bg-emerald-50 border border-emerald-300 rounded-2xl text-emerald-900 shadow-xs space-y-2">
          <div className="flex items-center gap-2 font-bold text-base text-emerald-800">
            <CheckCircle2 className="w-6 h-6 text-emerald-600 shrink-0" />
            Quy trình Night Audit đã hoàn tất thành công!
          </div>
          <div className="text-sm pl-8 space-y-1">
            <div>
              • <strong>Số đơn No-show đã xử lý hủy & giải phóng phòng:</strong> {executionResult.noShowBookingsCount} đơn
            </div>
            <div>
              • <strong>Tổng doanh thu chốt sổ ngày {executionResult.auditDate}:</strong> {formatVND(executionResult.totalDailyRevenue)}
            </div>
            <div>
              • <strong>Thời điểm chốt sổ:</strong> {new Date(executionResult.auditTimestamp).toLocaleString('vi-VN')}
            </div>
          </div>
        </div>
      )}

      {/* Executive Financial Dashboard Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs">
          <div className="flex items-center gap-2 text-xs font-bold text-blue-600 uppercase tracking-wider">
            <BedDouble className="w-4 h-4" />
            Phòng đang có khách
          </div>
          <div className="text-3xl font-extrabold text-neutral-900 mt-2">
            {auditSummary?.occupiedRoomsCount ?? 0}
          </div>
          <div className="text-xs text-neutral-400 mt-1">Phòng đang có khách lưu trú</div>
        </div>

        <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs">
          <div className="flex items-center gap-2 text-xs font-bold text-emerald-600 uppercase tracking-wider">
            <DollarSign className="w-4 h-4" />
            Doanh thu tiền phòng
          </div>
          <div className="text-2xl font-extrabold text-neutral-900 mt-2">
            {formatVND(auditSummary?.totalDailyRoomRevenue ?? 0)}
          </div>
          <div className="text-xs text-neutral-400 mt-1">Tiền phòng tích lũy trong ngày</div>
        </div>

        <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs">
          <div className="flex items-center gap-2 text-xs font-bold text-purple-600 uppercase tracking-wider">
            <Utensils className="w-4 h-4" />
            Doanh thu Dịch vụ & F&B
          </div>
          <div className="text-2xl font-extrabold text-neutral-900 mt-2">
            {formatVND(auditSummary?.totalDailyServiceRevenue ?? 0)}
          </div>
          <div className="text-xs text-neutral-400 mt-1">Minibar, F&B và dịch vụ phòng</div>
        </div>

        <div className="bg-white p-5 rounded-2xl border-2 border-red-500 shadow-xs bg-red-50/20">
          <div className="flex items-center gap-2 text-xs font-bold text-red-600 uppercase tracking-wider">
            <FileText className="w-4 h-4" />
            Tổng doanh thu trong ngày
          </div>
          <div className="text-2xl font-extrabold text-red-600 mt-2">
            {formatVND(auditSummary?.totalDailyRevenue ?? 0)}
          </div>
          <div className="text-xs text-neutral-500 mt-1">Chốt sổ kế toán ngày đối soát</div>
        </div>
      </div>

      {/* Audit Checklist & Danger Zone */}
      <div className="bg-white p-6 rounded-2xl border border-neutral-200 shadow-xs space-y-4">
        <h2 className="text-lg font-bold text-neutral-900 flex items-center gap-2">
          <AlertOctagon className="w-5 h-5 text-amber-500" />
          Nghiệp vụ tự động khi thực hiện Đóng Ngày
        </h2>

        <div className="space-y-3 text-sm text-neutral-600 bg-neutral-50 p-4 rounded-xl border border-neutral-200">
          <div className="flex items-start gap-2.5">
            <span className="font-bold text-red-600">1.</span>
            <span>
              <strong>Quét tự động No-Show:</strong> Mọi đơn đặt phòng có ngày nhận phòng trong hoặc trước ngày {auditDate} nhưng khách chưa tới check-in sẽ được chuyển sang trạng thái <code>NO_SHOW</code>.
            </span>
          </div>
          <div className="flex items-start gap-2.5">
            <span className="font-bold text-red-600">2.</span>
            <span>
              <strong>Giải phóng phòng trống:</strong> Toàn bộ các slot phòng vật lý được giữ cho khách No-show sẽ tự động được thu hồi và đưa về trạng thái <code>READY</code>.
            </span>
          </div>
          <div className="flex items-start gap-2.5">
            <span className="font-bold text-red-600">3.</span>
            <span>
              <strong>Đóng kỳ sổ sách kế toán:</strong> Lưu trữ bản ghi kiểm toán doanh thu hàng ngày cho ban giám đốc và bộ phận tài chính.
            </span>
          </div>
        </div>

        <div className="pt-2 flex justify-end">
          <Button
            onClick={() => setIsConfirmModalOpen(true)}
            disabled={isExecuting || !hotelId || isCompletedForDate}
            className="flex items-center gap-2 px-6 py-3.5 text-base font-bold"
          >
            <PlayCircle className="w-5 h-5" />
            {isExecuting
              ? 'Đang thực hiện đóng ngày...'
              : isCompletedForDate
              ? `Ngày ${auditDate} Đã Khóa Sổ`
              : 'Thực hiện Đóng Ngày (Night Audit)'}
          </Button>
        </div>
      </div>

      {/* Confirmation Modal */}
      <ConfirmModal
        isOpen={isConfirmModalOpen}
        onClose={() => setIsConfirmModalOpen(false)}
        onConfirm={handleExecuteNightAudit}
        variant="primary"
        confirmText="Xác nhận Đóng Ngày"
        isLoading={isExecuting}
        icon={<Moon className="w-6 h-6 text-red-600" />}
        title="Xác nhận Đóng Ngày & Khóa Sổ Doanh Thu"
        description={`Bạn có chắc chắn muốn thực hiện quy trình Night Audit cho ngày ${auditDate}? Hành động này sẽ tự động chuyển các đơn chưa check-in thành No-show và chốt sổ doanh thu ngày.`}
      />
    </div>
  );
};
