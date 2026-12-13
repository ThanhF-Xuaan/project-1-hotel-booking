import { apiClient } from '../../../core/api/client';
import type { PageResponse } from '../../../core/api/types';
import { getAccessToken } from '../../../core/auth/auth';
import { parseJwt } from '../../auth/utils/token.utils';
import type { StaffDto } from '../../identity/types/staff.types';
import type { HotelDto, RegionDto } from '../../organization/types/organization.types';
import type {
  DashboardKpiResponse,
  ExecutiveBiReportResponse,
  ExecutiveReportFilter,
  OccupancyTrendDto,
  RevenueTrendDto,
  StaffScopeInfo,
} from '../types/dashboard.types';

export const dashboardService = {
  getHotels: async (signal: AbortSignal): Promise<{ id: number; name: string; regionId?: number }[]> => {
    const hotels: { id: number; name: string; regionId?: number }[] = [];
    for (let page = 0; ; page += 1) {
      const { result } = await apiClient.post<PageResponse<HotelDto>>('/api/v1/hotels/filter',
        { page, pageSize: 50, sortBy: 'id', sortDirection: 'ASC', status: 'ACTIVE' }, { signal });
      if (!result || !Array.isArray(result.content)) throw new Error('Invalid hotel response');
      hotels.push(...result.content.map(({ id, name, regionId }) => ({ id, name, regionId })));
      if (result.last || result.empty) return hotels;
    }
  },
  getExecutiveKpis: async (hotelId: number, targetDate?: string): Promise<DashboardKpiResponse> => {
    const url = targetDate
      ? `/api/v1/dashboard/kpis?hotelId=${hotelId}&targetDate=${targetDate}`
      : `/api/v1/dashboard/kpis?hotelId=${hotelId}`;
    const res = await apiClient.get<DashboardKpiResponse>(url);
    if (res.code !== 200 || !res.result || res.result.hotelId !== hotelId) {
      throw new Error('Invalid dashboard KPI response');
    }
    return res.result;
  },

  getRevenueTrends: async (
    hotelId: number,
    startDate?: string,
    endDate?: string
  ): Promise<RevenueTrendDto[]> => {
    let url = `/api/v1/dashboard/revenue-trends?hotelId=${hotelId}`;
    if (startDate) url += `&startDate=${startDate}`;
    if (endDate) url += `&endDate=${endDate}`;
    const res = await apiClient.get<RevenueTrendDto[]>(url);
    if (res.code !== 200 || !Array.isArray(res.result)) throw new Error('Invalid revenue response');
    return res.result;
  },

  getOccupancyTrends: async (
    hotelId: number,
    startDate?: string,
    endDate?: string
  ): Promise<OccupancyTrendDto[]> => {
    let url = `/api/v1/dashboard/occupancy-trends?hotelId=${hotelId}`;
    if (startDate) url += `&startDate=${startDate}`;
    if (endDate) url += `&endDate=${endDate}`;
    const res = await apiClient.get<OccupancyTrendDto[]>(url);
    if (res.code !== 200 || !Array.isArray(res.result)) throw new Error('Invalid occupancy response');
    return res.result;
  },

  getRegions: async (signal: AbortSignal): Promise<Pick<RegionDto, 'id' | 'code' | 'name'>[]> => {
    try {
      const regions: Pick<RegionDto, 'id' | 'code' | 'name'>[] = [];
      for (let page = 0; ; page += 1) {
        const { result } = await apiClient.post<PageResponse<RegionDto>>(
          '/api/v1/regions/filter',
          { page, pageSize: 50, sortBy: 'id', sortDirection: 'ASC', status: 'ACTIVE' },
          { signal }
        );
        if (!result || !Array.isArray(result.content)) return regions;
        regions.push(...result.content.map(({ id, code, name }) => ({ id, code, name })));
        if (result.last || result.empty) return regions;
      }
    } catch {
      return [];
    }
  },

  getCurrentStaffScope: async (signal: AbortSignal): Promise<StaffScopeInfo | null> => {
    try {
      const token = getAccessToken();
      const subject = token ? parseJwt(token)?.sub : undefined;
      if (!subject || !/^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i.test(subject)) {
        return null;
      }
      const { result: staff } = await apiClient.get<StaffDto>(
        `/api/v1/staffs/keycloak/${subject}`,
        { signal }
      );
      if (!staff?.scopeType) return null;
      return {
        scopeType: staff.scopeType,
        scopeEntityId: staff.scopeEntityId,
      };
    } catch {
      return null;
    }
  },

  getExecutiveReport: async (
    filter: ExecutiveReportFilter,
    signal?: AbortSignal
  ): Promise<ExecutiveBiReportResponse> => {
    const res = await apiClient.post<ExecutiveBiReportResponse>(
      '/api/v1/analytics/reports/executive',
      filter,
      signal ? { signal } : undefined
    );
    if (res.code !== 200 || !res.result || !res.result.summary) {
      throw new Error('Invalid executive report response');
    }
    return res.result;
  },
};

export default dashboardService;
