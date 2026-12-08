export type GroupContractStatus =
  | 'DRAFT'
  | 'TENTATIVE'
  | 'DEPOSIT_PAID'
  | 'ROOMING_LIST_ATTACHED'
  | 'IN_HOUSE'
  | 'SETTLED'
  | 'COMPLETED'
  | 'NO_SHOW'
  | 'CANCELLED_NO_DEPOSIT'
  | 'CANCELLED';

export interface GroupRoomBlockResponse {
  id: number;
  contractId: number;
  hotelRoomTypeId: number;
  roomTypeName?: string;
  blockedRooms: number;
  pickedUpRooms: number;
  releasedRooms: number;
  negotiatedRatePerNight: number;
  status: string;
}

export interface GroupContractResponse {
  id: number;
  contractNumber: string;
  hotelId: number;
  hotelName?: string;
  companyId: number;
  companyName?: string;
  salesStaffId?: number;
  salesStaffName?: string;
  groupName: string;
  companyTaxCode: string;
  companyLegalRepresentative?: string;
  signerName?: string;
  signerTitle?: string;
  checkInDate: string;
  checkOutDate: string;
  totalRooms: number;
  totalGuests: number;
  subtotalAmount: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  vatRate: number;
  vatAmount: number;
  totalContractValue: number;
  depositRate: number;
  depositAmount: number;
  depositPaidAmount: number;
  depositDueDate?: string;
  depositPaidAt?: string;
  cutoffDate?: string;
  finalPaymentDueDate?: string;
  lockCheckin?: boolean;
  governingLaw?: string;
  status: GroupContractStatus;
  cancellationReason?: string;
  cancellationPolicyId?: number;
  cancellationPolicySnapshot?: string;
  cancellationPenaltyAmount?: number;
  refundAmount?: number;
  refundBankName?: string;
  refundBankAccount?: string;
  refundAccountHolder?: string;
  cancelledAt?: string;
  cancelledBy?: string;
  specialRequests?: string;
  masterFolioId?: number;
  masterFolioNumber?: string;
  createdAt: string;
  roomBlocks?: GroupRoomBlockResponse[];
}

export interface GroupContractSearchDto {
  hotelId?: number;
  keyword?: string;
  contractNumber?: string;
  groupName?: string;
  companyName?: string;
  status?: GroupContractStatus;
  checkInDateFrom?: string;
  checkInDateTo?: string;
  page?: number;
  pageSize?: number;
  size?: number;
  sortBy?: string;
  sortDirection?: 'ASC' | 'DESC';
}

export interface ContractRoomBlockItemRequest {
  hotelRoomTypeId: number;
  blockedRooms: number;
  negotiatedRatePerNight: number;
}

export interface GroupContractCreateRequest {
  inquiryId?: number;
  hotelId: number;
  companyId: number;
  groupName: string;
  companyTaxCode: string;
  companyLegalRepresentative?: string;
  signerName?: string;
  signerTitle?: string;
  checkInDate: string;
  checkOutDate: string;
  totalRooms: number;
  totalGuests: number;
  serviceFeeRate?: number;
  vatRate?: number;
  depositRate?: number;
  specialRequests?: string;
  governingLaw?: string;
  roomBlocks: ContractRoomBlockItemRequest[];
}

export interface GroupContractQuoteRequest {
  hotelId?: number;
  checkInDate: string;
  checkOutDate: string;
  serviceFeeRate?: number;
  vatRate?: number;
  depositRate?: number;
  roomBlocks: ContractRoomBlockItemRequest[];
}

export interface NightlyVatBreakdownItem {
  stayDate: string;
  subtotalAmount: number;
  serviceFeeAmount: number;
  taxableAmount: number;
  vatRate: number;
  vatAmount: number;
}

export interface GroupContractQuoteResponse {
  nights: number;
  totalRooms: number;
  subtotalAmount: number;
  serviceFeeRate: number;
  serviceFeeAmount: number;
  vatRate: number;
  vatAmount: number;
  totalContractValue: number;
  depositRate: number;
  depositAmount: number;
  nightlyBreakdown: NightlyVatBreakdownItem[];
}

export interface GroupContractDepositRequest {
  amount: number;
  paymentMethodId?: number;
  transactionReference: string;
  notes?: string;
}

export interface GroupContractCancelRequest {
  cancellationReason?: string;
  reason?: string;
  note?: string;
  bankName?: string;
  bankAccountNumber?: string;
  accountHolderName?: string;
  verificationCode?: string;
}

export interface GroupContractCancelPreviewResponse {
  contractId: number;
  contractNumber: string;
  companyName?: string;
  totalRooms: number;
  checkInDate: string;
  checkOutDate: string;
  cancelDate: string;
  daysUntilCheckIn: number;
  totalContractValue: number;
  depositRate: number;
  depositAmount: number;
  depositPaidAmount: number;
  penaltyRatePercentage: number;
  penaltyAmount: number;
  refundAmount: number;
  refundRouting: string;
  policyTierDescription: string;
  isEligibleForCancellation: boolean;
}

export type GroupInquiryStatus = 'PENDING' | 'QUOTED' | 'CONVERTED' | 'REJECTED' | 'EXPIRED';

export interface InquiryRoomTypeItemRequest {
  hotelRoomTypeId: number;
  requestedRooms: number;
}

export interface GroupInquiryCreateRequest {
  hotelId: number;
  companyName: string;
  taxCode?: string;
  contactName: string;
  contactPhone: string;
  contactEmail: string;
  checkInDate: string;
  checkOutDate: string;
  totalRooms: number;
  totalGuests: number;
  adultsCount?: number;
  childrenCount?: number;
  infantsCount?: number;
  estimatedBudget?: number;
  specialRequests?: string;
  requestedRoomTypes: InquiryRoomTypeItemRequest[];
}

export interface GroupInquiryRoomTypeResponse {
  id: number;
  hotelRoomTypeId: number;
  roomTypeName?: string;
  requestedRooms: number;
}

export interface GroupInquiryResponse {
  id: number;
  inquiryNumber: string;
  hotelId: number;
  hotelName?: string;
  companyName: string;
  taxCode?: string;
  contactName: string;
  contactPhone: string;
  contactEmail: string;
  checkInDate: string;
  checkOutDate: string;
  totalRooms: number;
  totalGuests: number;
  adultsCount?: number;
  childrenCount?: number;
  infantsCount?: number;
  estimatedBudget?: number;
  specialRequests?: string;
  status: GroupInquiryStatus;
  rejectionReason?: string;
  convertedContractId?: number;
  convertedContractNumber?: string;
  createdAt: string;
  roomTypes?: GroupInquiryRoomTypeResponse[];
  requestedRoomTypes?: GroupInquiryRoomTypeResponse[];
}

export interface GroupInquirySearchDto {
  hotelId?: number;
  keyword?: string;
  status?: GroupInquiryStatus;
  checkInDateFrom?: string;
  checkInDateTo?: string;
  page?: number;
  pageSize?: number;
  sortBy?: string;
  sortDirection?: 'ASC' | 'DESC';
}

export interface GroupBatchAssignRoomsRequest {
  autoAssign?: boolean;
  assignments?: {
    bookingRoomId: number;
    roomInstanceId: number;
  }[];
}

export interface GroupCheckInRequest {
  bookingRoomIds?: number[];
  allowPartial?: boolean;
  enforceLegalCheck?: boolean;
  allowMissingIdException?: boolean;
  missingIdExceptionReason?: string;
  overrideLockCheckin?: boolean;
  lockOverrideReason?: string;
  earlyCheckinDecision?: 'NONE' | 'APPLY' | 'WAIVE';
  surchargeRoutingTarget?: 'MASTER' | 'SUB_FOLIO';
  waiveReason?: string;
}

export interface EarlyCheckinSummary {
  applicable: boolean;
  standardCheckInTime?: string;
  timeDifferenceMinutes?: number;
  policyRule?: string;
  totalEstimatedSubtotal: number;
  totalEstimatedServiceFee: number;
  totalEstimatedVat: number;
  totalEstimatedWithTax: number;
  affectedRoomsCount: number;
}

export interface RoomCheckInPreviewItem {
  bookingRoomId: number;
  bookingDetailId: number;
  hotelRoomTypeId?: number;
  roomTypeName: string;
  bookingRoomStatus: string;
  roomInstanceId?: number;
  roomNumber?: string;
  roomInstanceStatus?: string;
  roomSlotReady: boolean;
  roomSlotBlockingReason?: string;
  stayGuestsCount: number;
  guestNames: string[];
  missingLegalFields: string[];
  legalReady: boolean;
  hasForeignGuest?: boolean;
  bcaDeclarationDeadline?: string;
  earlyCheckinProposal?: import('./booking.types').SurchargeProposalResponse;
  eligibleForCheckIn: boolean;
  ineligibleReason?: string;
  suggestedRoomInstanceId?: number;
  suggestedRoomNumber?: string;
}

export interface AvailableRoomCandidate {
  roomInstanceId: number;
  roomNumber: string;
  hotelRoomTypeId?: number;
  roomTypeName?: string;
  currentStatus: string;
  isAvailable: boolean;
  conflictReason?: string;
}

export interface GroupCheckInPreviewResponse {
  contractId?: number;
  contractNumber?: string;
  groupName?: string;
  contractStatus?: string;
  lockCheckin?: boolean;
  bookingId?: number;
  bookingNumber?: string;
  bookingStatus?: string;
  hotelId?: number;
  hotelName?: string;
  checkInDate?: string;
  checkOutDate?: string;
  totalRooms: number;
  checkedInRooms: number;
  expectedRooms: number;
  readyToCheckInRooms: number;
  earlyCheckinSummary?: EarlyCheckinSummary;
  rooms: RoomCheckInPreviewItem[];
  availableCandidates: AvailableRoomCandidate[];
}

export interface GroupCheckInResultResponse {
  contractId?: number;
  contractStatus?: string;
  bookingId?: number;
  bookingNumber?: string;
  requestedCount: number;
  succeededCount: number;
  failedCount: number;
  lodgingSyncedGuestsCount: number;
  surchargeActionApplied?: string;
  totalSurchargeAdded?: number;
  surchargeRoutingTarget?: string;
  outcomes: {
    bookingRoomId: number;
    roomNumber: string;
    success: boolean;
    message: string;
    guestCount: number;
  }[];
}

export interface GroupCheckOutRequest {
  bookingRoomIds?: number[];
  allowPartial?: boolean;
  lateCheckoutDecision?: 'NONE' | 'APPLY' | 'WAIVE';
  surchargeRoutingTarget?: 'MASTER' | 'SUB_FOLIO';
  waiveReason?: string;
}

export interface LateCheckoutSummary {
  applicable: boolean;
  standardCheckOutTime?: string;
  timeDifferenceMinutes?: number;
  policyRule?: string;
  totalEstimatedSubtotal: number;
  totalEstimatedServiceFee: number;
  totalEstimatedVat: number;
  totalEstimatedWithTax: number;
  affectedRoomsCount: number;
  conflictRoomsCount: number;
}

export interface RoomCheckOutPreviewItem {
  bookingRoomId: number;
  bookingDetailId: number;
  roomTypeName: string;
  bookingRoomStatus: string;
  roomInstanceId?: number;
  roomNumber?: string;
  roomInstanceStatus?: string;
  guestNames: string[];
  coveredByMasterAmount: number;
  personalSubFolioBalance: number;
  nextArrivalConflict: boolean;
  nextArrivalInfo?: string;
  lateCheckoutProposal?: import('./booking.types').SurchargeProposalResponse;
  eligibleForCheckOut: boolean;
  ineligibleReason?: string;
}

export interface GroupCheckOutPreviewResponse {
  contractId?: number;
  contractNumber?: string;
  groupName?: string;
  contractStatus?: string;
  masterFolioId?: number;
  masterFolioStatus?: string;
  masterFolioBalance?: number;
  bookingId?: number;
  bookingNumber?: string;
  hotelId?: number;
  hotelName?: string;
  checkInDate?: string;
  checkOutDate?: string;
  totalRooms: number;
  checkedInRooms: number;
  checkedOutRooms: number;
  lateCheckoutSummary?: LateCheckoutSummary;
  rooms: RoomCheckOutPreviewItem[];
}

export interface GroupCheckOutResultResponse {
  contractId?: number;
  contractStatus?: string;
  bookingId?: number;
  bookingNumber?: string;
  requestedCount: number;
  succeededCount: number;
  failedCount: number;
  surchargeActionApplied?: string;
  totalSurchargeAdded?: number;
  surchargeRoutingTarget?: string;
  outcomes: {
    bookingRoomId: number;
    roomNumber: string;
    success: boolean;
    message: string;
    personalBalanceRemaining: number;
    surchargeAppliedAmount: number;
  }[];
}
