export type MenuType = 'PRODUCT' | 'SERVICE';

export type ServicePricingType =
  | 'PER_STAY'
  | 'PER_NIGHT'
  | 'PER_PERSON'
  | 'PER_PERSON_PER_NIGHT'
  | 'PER_UNIT'
  | 'PER_USE';

export type ServiceOrderStatus = 'PENDING' | 'PREPARING' | 'DELIVERED' | 'COMPLETED' | 'CANCELLED';

export interface MasterItemCreateRequest {
  code: string;
  name: string;
  description?: string;
  itemType: MenuType;
  defaultBasePrice: number;
  taxCategoryId: number;
  pricingType?: ServicePricingType;
  unit?: string;
  status?: string;
}

export interface MasterItemUpdateRequest {
  name?: string;
  description?: string;
  defaultBasePrice?: number;
  taxCategoryId?: number;
  pricingType?: ServicePricingType;
  unit?: string;
  status?: string;
}

export interface MasterItemSearchDto {
  code?: string;
  name?: string;
  itemType?: MenuType;
  taxCategoryId?: number;
  status?: string;
  page?: number;
  pageSize?: number;
}

export interface MasterItemResponse {
  id: number;
  code: string;
  name: string;
  description?: string;
  itemType: MenuType;
  defaultBasePrice: number;
  taxCategoryId: number;
  taxCategoryName?: string;
  pricingType?: ServicePricingType;
  unit?: string;
  status: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface MenuCreateRequest {
  hotelId: number;
  masterItemId: number;
  customName?: string;
  taxCategoryId: number;
  menuType: MenuType;
  name: string;
  description?: string;
  basePrice: number;
  stockQuantity?: number;
  pricingType?: ServicePricingType;
}

export interface MenuUpdateRequest {
  taxCategoryId?: number;
  masterItemId?: number;
  customName?: string;
  name?: string;
  description?: string;
  basePrice?: number;
  status?: string;
  stockQuantity?: number;
  pricingType?: ServicePricingType;
}

export interface MenuSearchDto {
  hotelId?: number;
  menuType?: MenuType;
  name?: string;
  status?: string;
  page?: number;
  pageSize?: number;
}

export interface MenuResponse {
  id: number;
  hotelId?: number;
  hotelName?: string;
  taxCategoryId: number;
  taxCategoryName?: string;
  vatRate?: number;
  menuType: MenuType;
  name: string;
  description?: string;
  basePrice: number;
  status: string;
  masterItemId?: number;
  masterItemCode?: string;
  customName?: string;
  unit?: string;
  stockQuantity?: number;
  pricingType?: ServicePricingType;
  createdAt?: string;
  updatedAt?: string;
}

export type ServiceOrderPaymentMethod = 'POST_TO_ROOM' | 'POST_TO_MASTER' | 'CASH' | 'VNPAY';

export type ServiceOrderPaymentStatus = 'UNPAID' | 'PAID';

export interface OrderItemRequest {
  menuId: number;
  quantity: number;
}

export interface ServiceOrderCreateRequest {
  hotelId?: number;
  referenceType?: 'BOOKING' | 'BOOKING_ROOM' | 'STAY_GUEST' | 'CONTRACT' | 'WALK_IN';
  referenceId?: number;
  bookingId?: number;
  roomInstanceId?: number;
  paymentMethod?: ServiceOrderPaymentMethod;
  paymentStatus?: ServiceOrderPaymentStatus;
  items: OrderItemRequest[];
}

export interface ServiceOrderSearchDto {
  hotelId?: number;
  referenceType?: 'BOOKING' | 'BOOKING_ROOM' | 'STAY_GUEST' | 'CONTRACT' | 'WALK_IN';
  referenceId?: number;
  bookingId?: number;
  contractId?: number;
  roomInstanceId?: number;
  orderNumber?: string;
  status?: ServiceOrderStatus;
  page?: number;
  pageSize?: number;
}

export interface ServiceOrderDetailResponse {
  id: number;
  menuId: number;
  itemType: string;
  itemName: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  vatRate: number;
  vatAmount: number;
  totalAmount: number;
}

export interface ServiceOrderResponse {
  id: number;
  orderNumber: string;
  referenceType?: 'BOOKING' | 'BOOKING_ROOM' | 'STAY_GUEST' | 'CONTRACT' | 'WALK_IN';
  referenceId?: number;
  bookingId: number;
  bookingNumber?: string;
  roomInstanceId: number;
  roomNumber?: string;
  contractId?: number;
  contractNumber?: string;
  groupName?: string;
  paymentMethod?: ServiceOrderPaymentMethod;
  paymentStatus?: ServiceOrderPaymentStatus;
  subTotal: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  vatAmount: number;
  totalAmount: number;
  status: ServiceOrderStatus;
  issuedAt: string;
  createdAt: string;
  details: ServiceOrderDetailResponse[];
}

export interface RoomHousekeepingStatusResponse {
  roomInstanceId: number;
  roomNumber: string;
  hotelRoomTypeId?: number;
  roomTypeName?: string;
  hotelId: number;
  hotelName?: string;
  currentStatus: string; // READY, OCCUPIED, CLEANING, DIRTY, MAINTENANCE
  guestName?: string;
  bookingNumber?: string;
  checkOutDate?: string;
}

export interface RoomStatusUpdateRequest {
  status: string;
}

export interface NightAuditRequest {
  hotelId: number;
  auditDate: string;
}

export interface NightAuditResponse {
  hotelId: number;
  auditDate: string;
  noShowBookingsCount: number;
  occupiedRoomsCount: number;
  totalDailyRoomRevenue: number;
  totalDailyServiceRevenue: number;
  totalDailyRevenue: number;
  auditTimestamp: string;
  status: string;
}

export type MaintenanceBlockType = 'OOO' | 'OOS';

export type MaintenanceBlockStatus = 'ACTIVE' | 'COMPLETED' | 'CANCELLED';

export interface MaintenanceBlockDto {
  id: number;
  roomInstanceId: number;
  roomNumber: string;
  hotelId?: number;
  hotelName?: string;
  hotelRoomTypeId?: number;
  roomTypeName?: string;
  blockType: MaintenanceBlockType;
  startDate: string;
  endDate: string;
  reason: string;
  notes?: string;
  status: MaintenanceBlockStatus;
  maintenanceTicketId?: number;
  createdByStaffId?: number;
  updatedByStaffId?: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface CreateMaintenanceBlockRequest {
  roomInstanceId: number;
  blockType: MaintenanceBlockType;
  startDate: string;
  endDate: string;
  reason: string;
  notes?: string;
  maintenanceTicketId?: number;
}

export interface UpdateMaintenanceBlockRequest {
  blockType?: MaintenanceBlockType;
  startDate?: string;
  endDate?: string;
  reason?: string;
  notes?: string;
  maintenanceTicketId?: number;
}

export interface MaintenanceBlockSearchDto {
  roomInstanceId?: number;
  hotelId?: number;
  blockType?: string;
  status?: string;
  fromDate?: string;
  toDate?: string;
  page?: number;
  pageSize?: number;
}

export const BLOCK_TYPE_OPTIONS = [
  { value: 'OOO', label: 'OOO (Out of Order) - Trừ khỏi quỹ phòng bán' },
  { value: 'OOS', label: 'OOS (Out of Service) - Sửa chữa tạm thời, giữ quỹ phòng' },
];

export const BLOCK_STATUS_OPTIONS = [
  { value: 'ACTIVE', label: 'Đang khóa (ACTIVE)' },
  { value: 'COMPLETED', label: 'Đã hoàn tất (COMPLETED)' },
  { value: 'CANCELLED', label: 'Đã hủy (CANCELLED)' },
];
