export type DocumentType = 'CCCD' | 'PASSPORT' | 'VNEID' | 'CMND' | 'DRIVER_LICENSE' | 'OTHER';
export type Gender = 'MALE' | 'FEMALE' | 'OTHER';
export type BookingGuestType = 'ADULT' | 'CHILD' | 'INFANT';

export interface StayGuestResponse {
  id: number;
  hotelId: number;
  hotelName?: string;
  bookingId?: number;
  bookingRoomId?: number;
  roomId: number;
  roomNumber: string;
  fullName: string;
  dateOfBirth?: string;
  guestType?: BookingGuestType;
  gender?: Gender;
  nationality?: string;
  documentType?: DocumentType;
  documentNumber?: string;
  permanentAddress?: string;
  currentAddress?: string;
  checkInTime?: string;
  expectedCheckOutTime?: string;
  actualCheckOutTime?: string;
  reasonForStay?: string;
  visaNumber?: string;
  visaExpiryDate?: string;
  entryDate?: string;
  entryPort?: string;
  missingIdExceptionReason?: string;
  exceptionApprovedBy?: number;
  exceptionApprovedAt?: string;
  documentImageUrl?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface StayGuestCreateRequest {
  hotelId: number;
  bookingId?: number;
  bookingRoomId?: number;
  roomId: number;
  roomNumber: string;
  fullName: string;
  dateOfBirth?: string;
  guestType?: BookingGuestType;
  gender?: Gender;
  nationality?: string;
  documentType?: DocumentType;
  documentNumber?: string;
  permanentAddress?: string;
  currentAddress?: string;
  checkInTime?: string;
  expectedCheckOutTime?: string;
  reasonForStay?: string;
  visaNumber?: string;
  visaExpiryDate?: string;
  entryDate?: string;
  entryPort?: string;
  missingIdExceptionReason?: string;
  documentImageUrl?: string;
}

export interface StayGuestUpdateRequest {
  fullName?: string;
  dateOfBirth?: string;
  guestType?: BookingGuestType;
  gender?: Gender;
  nationality?: string;
  documentType?: DocumentType;
  documentNumber?: string;
  permanentAddress?: string;
  currentAddress?: string;
  expectedCheckOutTime?: string;
  actualCheckOutTime?: string;
  reasonForStay?: string;
  visaNumber?: string;
  visaExpiryDate?: string;
  entryDate?: string;
  entryPort?: string;
  missingIdExceptionReason?: string;
  documentImageUrl?: string;
}
