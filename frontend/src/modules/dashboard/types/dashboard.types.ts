export interface DashboardKpiResponse {
  hotelId: number;
  hotelName: string;
  targetDate: string;

  // Core Hotel Industry Metrics
  occupancyRate: number;        // OCC %
  averageDailyRate: number;     // ADR (VND)
  revPar: number;               // RevPAR (VND)

  // Inventory & Volume Metrics
  totalActiveRooms: number;
  occupiedRooms: number;
  availableRooms: number;
  outOfServiceRooms: number;

  // Revenue Stream
  totalRoomRevenue: number;
  totalServiceRevenue: number;
  totalRevenueToday: number;

  // Operations Quick Feed
  arrivalsTodayCount: number;
  departuresTodayCount: number;
  inHouseGuestsCount: number;
}

export interface RevenueTrendDto {
  date: string;
  roomRevenue: number;
  serviceRevenue: number;
  totalRevenue: number;
}

export interface OccupancyTrendDto {
  date: string;
  totalRooms: number;
  occupiedRooms: number;
  occupancyRate: number;
}

export type DashboardScope = 'HOTEL' | 'REGION' | 'CHAIN';

export type DatePresetKey = 'TODAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS' | 'THIS_MONTH' | 'CUSTOM';

export interface StaffScopeInfo {
  scopeType: 'CHAIN' | 'REGION' | 'PROPERTY';
  scopeEntityId?: number;
}

export interface ExecutiveReportFilter {
  scope: DashboardScope;
  regionId?: number;
  hotelId?: number;
  startDate: string;
  endDate: string;
  granularity?: 'DAY' | 'MONTH' | 'YEAR';
}

export interface ExecutiveKpiSummaryDto {
  occupancyRate: number;
  averageDailyRate: number;
  revPar: number;
  totalRooms?: number;
  totalActiveRooms: number;
  availableRoomNights: number;
  occupiedRoomNights: number;
  availableRooms?: number;
  occupiedRooms?: number;
  outOfServiceRooms?: number;
  totalRoomRevenue: number;
  totalFnbRevenue: number;
  totalOtherRevenue: number;
  totalGrossRevenue?: number;
  totalRevenue: number;
}

export interface DepartmentRevenueBreakdownDto {
  roomRevenue: number;
  breakfastRevenue: number;
  banquetRevenue: number;
  restaurantRevenue: number;
  totalFnbRevenue: number;
  spaRevenue: number;
  minibarRevenue: number;
  laundryRevenue: number;
  transportRevenue: number;
  miscellaneousRevenue: number;
  totalOtherRevenue: number;
  totalServiceRevenue: number;
  totalDepartmentRevenue: number;
  roomPercentage: number;
  fnbPercentage: number;
  otherPercentage: number;
}

export interface SegmentRevenueBreakdownDto {
  fitRevenue: number;
  gitRevenue: number;
  fitRoomNights: number;
  gitRoomNights: number;
  fitSharePercentage: number;
  gitSharePercentage: number;
}

export interface RegionPerformanceDto {
  regionId: number;
  regionCode?: string;
  regionName: string;
  hotelCount?: number;
  occupancyRate: number;
  averageDailyRate: number;
  revPar: number;
  roomRevenue: number;
  fnbRevenue: number;
  totalRevenue: number;
  contributePercentage: number;
}

export interface HotelPerformanceDto {
  hotelId: number;
  hotelName: string;
  regionId?: number;
  regionName?: string;
  occupancyRate: number;
  averageDailyRate: number;
  revPar: number;
  roomRevenue: number;
  fnbRevenue: number;
  otherRevenue: number;
  totalRevenue: number;
  rank: number;
}

export interface BiTrendPointDto {
  date: string;
  periodLabel: string;
  occupancyRate: number;
  adr: number;
  revPar: number;
  roomRevenue: number;
  fnbRevenue: number;
  otherRevenue: number;
  totalRevenue: number;
}

export interface ExecutiveBiReportResponse {
  scope: DashboardScope;
  scopeName: string;
  startDate: string;
  endDate: string;
  isProvisional: boolean;
  provisionalNotice?: string;
  summary: ExecutiveKpiSummaryDto;
  departmentRevenue?: DepartmentRevenueBreakdownDto;
  segmentRevenue?: SegmentRevenueBreakdownDto;
  regionBreakdowns: RegionPerformanceDto[];
  hotelBreakdowns: HotelPerformanceDto[];
  trends: BiTrendPointDto[];
}
