import type { StayGuestResponse } from '../../operation/types/stayGuest.types';

export type BookingType = 'FIT' | 'GIT' | 'CORPORATE';

export type BookingStatus = 'CONFIRMED' | 'CANCELLED' | 'NO_SHOW';

export type BookingRoomStatus = 'EXPECTED' | 'CHECKED_IN' | 'CHECKED_OUT' | 'NO_SHOW' | 'CANCELLED';

export type BookingChargeType =
  | 'EARLY_CHECKIN'
  | 'LATE_CHECKOUT'
  | 'EXTRA_PERSON'
  | 'EXTRA_BED'
  | 'PENALTY'
  | 'OTHER';

export type BookingGuestType = 'ADULT' | 'CHILD' | 'INFANT';

export interface BookingGuestItemRequest {
  firstName: string;
  lastName: string;
  fullName?: string;
  birthDate?: string;
  guestType?: BookingGuestType;
  identityType?: string;
  identityNumber?: string;
}

export interface BookingRoomItemRequest {
  hotelRoomTypeId: number;
  checkInDate: string;
  checkOutDate: string;
  quantity?: number;
  adultCount?: number;
  childCount?: number;
  infantCount?: number;
  roomInstanceId?: number;
  guests?: BookingGuestItemRequest[];
}

export interface BookingCreateRequest {
  hotelId: number;
  guestId?: number;
  customerName?: string;
  customerPhone?: string;
  customerEmail?: string;
  customerNationality?: string;
  customerIdentityType?: string;
  customerIdentityNumber?: string;
  sessionId?: string;
  companyId?: number;
  bookingType?: BookingType;
  serviceFeeRate?: number;
  voucherCode?: string;
  rooms: BookingRoomItemRequest[];
  selectedServices?: Array<{ menuId: number; quantity: number }>;
}

export interface BookingSearchDto {
  hotelId?: number;
  guestId?: number;
  bookingNumber?: string;
  roomNumber?: string;
  bookingType?: BookingType;
  groupContractId?: number;
  status?: BookingStatus;
  checkInDate?: string;
  checkOutDate?: string;
  isAssigned?: boolean;
  page?: number;
  pageSize?: number;
  size?: number;
}

export interface BookingStatusUpdateRequest {
  status: BookingStatus;
}

export interface RoomAssignmentRequest {
  roomInstanceId: number;
}

export interface BookingChargeCreateRequest {
  chargeType: BookingChargeType;
  itemName: string;
  description?: string;
  quantity: number;
  unitPrice: number;
  serviceFeeRate?: number;
  vatRate?: number;
}

export interface BookingGuestResponse {
  id: number;
  firstName: string;
  lastName: string;
  fullName: string;
  birthDate?: string;
  guestType: BookingGuestType;
  identityType?: string;
  identityNumber?: string;
}

export interface BookingDailyRateResponse {
  id: number;
  stayDate: string;
  basePrice: number;
  discountAmount: number;
  surchargeAmount: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  taxCategoryId?: number;
  taxCategoryName?: string;
  vatPercent: number;
  vatAmount: number;
  netPrice: number;
  status: string;
}

export interface BookingChargeResponse {
  id: number;
  bookingRoomId: number;
  chargeType: BookingChargeType;
  itemName: string;
  description?: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  vatRate: number;
  vatAmount: number;
  totalAmount: number;
  issuedAt: string;
}

export interface BookingRoomResponse {
  id: number;
  bookingDetailId: number;
  roomInstanceId?: number;
  roomNumber?: string;
  adultCount: number;
  childCount: number;
  infantCount: number;
  guestCount: number;
  status: BookingRoomStatus;
  actualCheckInAt?: string;
  actualCheckOutAt?: string;
  assignedAt?: string;
  bookingGuests: BookingGuestResponse[];
  stayGuests?: StayGuestResponse[];
  dailyRates: BookingDailyRateResponse[];
  charges: BookingChargeResponse[];
}

export interface BookingDetailResponse {
  id: number;
  bookingId: number;
  hotelRoomTypeId: number;
  roomTypeName: string;
  quantity: number;
  checkInDate: string;
  checkOutDate: string;
  bookingRooms: BookingRoomResponse[];
}

export interface BookingResponse {
  id: number;
  hotelId: number;
  hotelName: string;
  guestId: number;
  guestName: string;
  guestPhone: string;
  companyId?: number;
  companyName?: string;
  bookingType: BookingType;
  bookingNumber: string;
  subtotalAmount: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  totalVatAmount: number;
  totalAmount: number;
  status: BookingStatus;
  issuedAt?: string;
  createdAt: string;
  updatedAt: string;
  bookingDetails: BookingDetailResponse[];
}

export interface SurchargePreviewRequest {
  chargeType: BookingChargeType;
  actualTime?: string;
}

export interface SurchargeProposalResponse {
  applicable: boolean;
  chargeType: BookingChargeType;
  standardTime: string;
  actualTime: string;
  timeDifferenceMinutes: number;
  policyRule: string;
  baseRoomRate: number;
  suggestedPercentage: number;
  suggestedAmount: number;
  suggestedItemName: string;
  defaultServiceFeeRate?: number;
  defaultVatRate?: number;
}

export interface SettlementLineItemDto {
  lineType: 'ROOM_RATE' | 'SURCHARGE' | 'PENALTY' | 'SERVICE' | 'PRODUCT' | string;
  referenceId?: number;
  description: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
  serviceFeeRate?: number;
  serviceFeeAmount?: number;
  vatRate?: number;
  vatAmount?: number;
  totalAmount: number;
  paymentMethod?: string;
  paymentStatus?: string;
  orderNumber?: string;
  masterCoveredAmount?: number;
  paidAmount?: number;
  remainingAmount?: number;
  settlementStatus?:
    | 'MASTER'
    | 'PARTIAL_MASTER'
    | 'PARTIAL_MASTER_PAID'
    | 'PAID'
    | 'PARTIAL_PAID'
    | 'VOIDED'
    | 'UNPAID'
    | string;
}

export interface CheckoutSettlementResponse {
  bookingId: number;
  bookingRoomId: number;
  bookingNumber: string;
  roomNumber: string;
  roomTypeName: string;
  guestName: string;
  guestPhone: string;
  totalRoomCharges: number;
  totalSurcharges: number;
  noShowPenaltyAmount?: number;
  totalServiceCharges: number;
  grandTotal: number;
  totalPaid: number;
  masterCoveredAmount?: number;
  customerPaidAmount?: number;
  balanceDue: number;
  netOverpaymentAmount?: number;
  canCheckOut: boolean;
  lineItems: SettlementLineItemDto[];
  paymentHistory: SettlementPaymentHistoryDto[];
}

export interface SettlementPaymentHistoryDto {
  id?: number;
  paymentMethod?: string;
  paymentPurpose?: string;
  transactionReference?: string;
  paidAt?: string;
  totalAmount?: number;
}

export interface ItemizedSurchargeDto {
  extraAdultsCount: number;
  extraAdultsSurchargeTotal: number;
  extraChildrenCount: number;
  extraChildrenSurchargeTotal: number;
  infantsCount: number;
  infantsSurchargeTotal: number;
  extraBedsCount: number;
  extraBedsSurchargeTotal: number;
  totalSurchargeAmount: number;
  surchargeNotes?: string[];
}

export interface WalkInQuoteRoomItemRequest {
  hotelRoomTypeId: number;
  adultCount?: number;
  childCount?: number;
  infantCount?: number;
  extraBeds?: number;
}

export interface WalkInQuoteRequest {
  hotelId: number;
  checkInDate: string;
  checkOutDate: string;
  actualCheckInTime?: string;
  rooms: WalkInQuoteRoomItemRequest[];
}

export interface WalkInQuoteRoomItemResponse {
  roomIndex: number;
  hotelRoomTypeId: number;
  roomTypeName: string;
  adultCount: number;
  childCount: number;
  infantCount: number;
  extraBeds: number;
  dailyRates?: unknown[];
  netPrice: number;
  vatAmount: number;
  serviceFeeAmount: number;
  totalPrice: number;
  capacitySurcharge?: ItemizedSurchargeDto;
  earlyCheckinProposal?: SurchargeProposalResponse;
}

export interface WalkInQuoteResponse {
  hotelId: number;
  checkInDate: string;
  checkOutDate: string;
  rooms: WalkInQuoteRoomItemResponse[];
  subtotalAmount: number;
  totalServiceFeeAmount: number;
  totalVatAmount: number;
  totalSurchargesAmount: number;
  totalAmount: number;
}

export interface NewCompanyRequest {
  name: string;
  taxCode?: string;
  address?: string;
  contactName?: string;
  contactPhone?: string;
  contactEmail?: string;
}

export interface NewGuestRequest {
  fullName: string;
  phone: string;
  email?: string;
  identityType?: string;
  identityNumber?: string;
  birthDate?: string;
  nationality?: string;
}

export interface WalkInStayGuestRequest {
  fullName: string;
  birthDate?: string;
  guestType?: BookingGuestType;
  gender?: 'MALE' | 'FEMALE' | 'OTHER';
  identityType?: string;
  identityNumber?: string;
  nationality?: string;
  permanentAddress?: string;
  isPrimaryGuest?: boolean;
}

export interface WalkInRoomItemRequest {
  hotelRoomTypeId: number;
  roomInstanceId: number;
  adultCount?: number;
  childCount?: number;
  infantCount?: number;
  extraBeds?: number;
  stayGuests: WalkInStayGuestRequest[];
}

export interface WalkInConfirmedChargeRequest {
  roomInstanceId?: number;
  chargeType: BookingChargeType;
  amount: number;
  description: string;
  isWaived?: boolean;
  waivedReason?: string;
}

export interface WalkInServiceItemRequest {
  roomInstanceId?: number;
  menuItemId: number;
  quantity: number;
  note?: string;
}

export interface WalkInPaymentRequest {
  paymentMethod: 'CASH' | 'CREDIT_CARD' | 'BANK_TRANSFER' | 'VNPAY';
  paymentPurpose: 'FULL_PAYMENT' | 'DEPOSIT';
  amount: number;
  transactionReference?: string;
}

export interface WalkInBookingRequest {
  hotelId: number;
  bookingType?: BookingType;
  companyId?: number;
  newCompany?: NewCompanyRequest;
  guestId?: number;
  newGuest?: NewGuestRequest;
  checkInDate: string;
  checkOutDate: string;
  notes?: string;
  rooms: WalkInRoomItemRequest[];
  confirmedCharges?: WalkInConfirmedChargeRequest[];
  serviceItems?: WalkInServiceItemRequest[];
  payment: WalkInPaymentRequest;
}

export interface BookingNoShowRequest {
  reason: string;
}

export interface BookingCancelPreviewResponse {
  bookingId: number;
  bookingNumber: string;
  bookingRoomId?: number;
  roomNumber?: string;
  roomTypeName?: string;
  cancelledRoomsCount: number;
  checkInDate: string;
  cancelDate: string;
  daysUntilCheckIn: number;
  penaltyRatePercentage: number;
  roomAmount: number;
  cancellationPenalty: number;
  preorderedServicesTotal: number;
  addonChargesTotal: number;
  nonRefundableTotal: number;
  totalPaid: number;
  refundAmount: number;
  refundRouting: 'NO_REFUND' | 'AUTO_REFUND' | 'AUTO_GATEWAY_REFUND' | 'WAITING_FINANCE_APPROVAL';
  policyDescription: string;
  isFullBookingCancellation: boolean;
}

export interface BookingCancelRequest {
  reason: string;
  bankAccountNumber?: string;
  bankName?: string;
  accountHolderName?: string;
}

export interface BookingCancelResponse {
  bookingId: number;
  bookingNumber: string;
  bookingRoomId?: number;
  cancelledRoomsCount: number;
  bookingStatus: string;
  roomStatus?: string;
  cancellationPenalty: number;
  refundAmount: number;
  refundPaymentReference?: string;
  refundRouting: string;
  cancelledBy: string;
  cancelledAt: string;
  message: string;
}

export interface RoomSwapRequest {
  targetRoomInstanceId: number;
  reason: string;
  isComplimentary?: boolean;
  effectiveDate?: string;
}

export interface RoomSwapResponse {
  swapRecordId: number;
  bookingId: number;
  bookingNumber: string;
  bookingRoomId: number;
  previousRoomInstanceId: number;
  previousRoomNumber: string;
  previousRoomTypeName: string;
  newRoomInstanceId: number;
  newRoomNumber: string;
  newRoomTypeName: string;
  swapDate: string;
  effectiveDate?: string;
  reason: string;
  isUpgrade: boolean;
  isComplimentary: boolean;
  priceDifference: number;
  roomStatus: BookingRoomStatus;
  swappedAt: string;
  performedBy: string;
}

export interface RoomingListErrorDto {
  rowNumber: number;
  column?: string;
  field?: string;
  error?: string;
  message?: string;
}

export interface RoomingListRowDto {
  rowNumber: number;
  roomNumber?: string;
  roomGroup?: string;
  fullName: string;
  guestType?: string;
  guestTypeRaw?: string;
  gender?: string;
  genderRaw?: string;
  dateOfBirth?: string;
  dateOfBirthRaw?: string;
  nationality?: string;
  documentType?: string;
  documentNumber?: string;
  idNumber?: string;
  permanentAddress?: string;
  phone?: string;
  email?: string;
  note?: string;
  bcaReady?: boolean;
  isValid?: boolean;
  valid?: boolean;
  errors?: (string | RoomingListErrorDto)[];
  warnings?: string[];
}

export interface RoomingListPreviewResponse {
  bookingId: number;
  bookingNumber: string;
  totalRows: number;
  validCount?: number;
  validRowsCount?: number;
  errorCount?: number;
  errorRowsCount?: number;
  rows: RoomingListRowDto[];
  errors: RoomingListErrorDto[];
}

export interface RoomingListImportResultResponse {
  bookingId: number;
  bookingNumber: string;
  totalRows: number;
  importedCount: number;
  skippedCount: number;
  errorCount: number;
  errors: RoomingListErrorDto[];
}

export interface RoomingListConfirmRequest {
  guests: RoomingListRowDto[];
}
