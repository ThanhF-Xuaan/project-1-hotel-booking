import type { BaseSearchDto } from '../../../core/api/types'

export interface RoomTypeDto {
  id: number
  code: string
  name: string
  status: string
  createdAt: string
  updatedAt: string
}

export interface RoomTypeCreateRequest {
  code: string
  name: string
  status?: string
}

export interface RoomTypeUpdateRequest {
  name: string
  status?: string
}

export interface RoomTypeSearchDto extends BaseSearchDto {
  keyword?: string
  status?: string
}

// ==================== ROOM BED ====================
export interface RoomBedDto {
  id: number
  name: string
  size?: string
  status: string
  createdAt?: string
  updatedAt?: string
}

export interface RoomBedCreateRequest {
  name: string
  size?: string
  status?: string
}

export interface RoomBedUpdateRequest {
  name: string
  size?: string
  status?: string
}

export interface RoomBedSearchDto extends BaseSearchDto {
  keyword?: string
  status?: string
}

// ==================== ROOM FEATURE ====================
export interface RoomFeatureDto {
  id: number
  code: string
  name: string
  category?: string
  status: string
  description?: string
  createdAt?: string
  updatedAt?: string
}

export interface RoomFeatureCreateRequest {
  code: string
  name: string
  category?: string
  status?: string
}

export interface RoomFeatureUpdateRequest {
  name: string
  category?: string
  status?: string
}

export interface RoomFeatureSearchDto extends BaseSearchDto {
  keyword?: string
  category?: string
  status?: string
}

// ==================== HOTEL ROOM TYPE BED ====================
export interface HotelRoomTypeBedDto {
  roomBedId: number
  roomBedName: string
  roomBedSize?: string
  baseQuantity: number
}

export interface HotelRoomTypeBedItemRequest {
  roomBedId: number
  baseQuantity: number
}

// ==================== HOTEL ROOM TYPE ====================
export interface HotelRoomTypeDto {
  id: number
  hotelId: number
  hotelName: string
  roomTypeId: number
  roomTypeCode: string
  roomTypeName: string
  taxCategoryId: number
  standardAdults: number
  standardChildren: number
  maxAdults: number
  maxChildren: number
  maxInfants: number
  maxTotalGuests: number
  maxBeds: number
  extraBeds: number
  basePrice: number
  totalQuantity: number
  status: string
  coverImageUrl?: string
  beds?: HotelRoomTypeBedDto[]
  features?: RoomFeatureDto[]
  createdAt: string
  updatedAt: string
}

export interface HotelRoomTypeCreateRequest {
  hotelId: number
  roomTypeId: number
  taxCategoryId: number
  standardAdults?: number
  standardChildren?: number
  maxAdults?: number
  maxChildren?: number
  maxInfants?: number
  maxTotalGuests?: number
  maxBeds?: number
  extraBeds?: number
  basePrice: number
  totalQuantity: number
  status?: string
  featureIds?: number[]
  beds?: HotelRoomTypeBedItemRequest[]
}

export interface HotelRoomTypeUpdateRequest {
  taxCategoryId?: number
  standardAdults?: number
  standardChildren?: number
  maxAdults?: number
  maxChildren?: number
  maxInfants?: number
  maxTotalGuests?: number
  maxBeds?: number
  extraBeds?: number
  basePrice?: number
  totalQuantity?: number
  status?: string
  featureIds?: number[]
  beds?: HotelRoomTypeBedItemRequest[]
}

export interface HotelRoomTypeSearchDto extends BaseSearchDto {
  hotelId?: number
  roomTypeId?: number
  adults?: number
  children?: number
  minPrice?: number
  maxPrice?: number
  status?: string
}

// ==================== ROOM INSTANCE ====================
export interface RoomInstanceDto {
  id: number
  hotelId: number
  hotelName: string
  hotelRoomTypeId: number
  roomTypeCode: string
  roomTypeName: string
  roomNumber: string
  currentStatus: 'READY' | 'OCCUPIED' | 'CLEANING' | 'DIRTY' | 'MAINTENANCE' | 'BLOCKED' | string
  maxAdults?: number
  maxChildren?: number
  maxTotalGuests?: number
  maxBeds?: number
  createdAt: string
  updatedAt: string
}

export interface RoomInstanceCreateRequest {
  hotelId: number
  hotelRoomTypeId: number
  roomNumber: string
  currentStatus?: string
}

export interface RoomInstanceUpdateRequest {
  hotelRoomTypeId: number
  roomNumber: string
  currentStatus: string
}

export interface RoomInstanceSearchDto extends BaseSearchDto {
  hotelId?: number
  hotelRoomTypeId?: number
  roomNumber?: string
  currentStatus?: string
}

export interface RoomAvailabilityDto {
  id: number
  hotelRoomTypeId: number
  date: string
  totalRooms: number
  bookedRooms: number
  lockedRooms: number
  oooRooms: number
  availableCount: number
  lockedUntil?: string
  version: number
}

// ==================== ROOM INCLUSIONS ====================
export interface HotelRoomTypeInclusionDto {
  id: number
  menuId?: number
  masterItemId?: number
  sourceType: 'CHAIN_MASTER' | 'HOTEL_MENU'
  referenceType?: string
  referenceId?: number
  name: string
  unit?: string
  quantity: number
  frequency: 'PER_NIGHT' | 'PER_STAY'
  targetType: 'PER_ROOM' | 'PER_ADULT' | 'PER_GUEST'
  description?: string
}

export interface HotelRoomTypeInclusionRequest {
  menuId?: number
  masterItemId?: number
  quantity: number
  frequency: 'PER_NIGHT' | 'PER_STAY'
  targetType: 'PER_ROOM' | 'PER_ADULT' | 'PER_GUEST'
  customDisplayName?: string
  description?: string
}

// ==================== ROOM ASSIGNMENT CANDIDATE (SPARSE DATA) ====================
export interface RoomAssignmentCandidateDto {
  id: number
  roomNumber: string
  hotelId: number
  hotelName: string
  hotelRoomTypeId: number
  roomTypeCode: string
  roomTypeName: string
  floorNumber?: number
  currentStatus: string
  isAvailable: boolean
  isSameRoomType: boolean
  conflictReason?: string | null
  available?: boolean
  sameRoomType?: boolean
}

export interface RoomAssignmentCandidateSearchDto {
  hotelId: number
  checkInDate: string
  checkOutDate: string
  targetHotelRoomTypeId?: number
  excludeBookingRoomId?: number
}

// ==================== ROOM SLOT TIMELINE HISTORY ====================
export interface RoomSlotTimelineDto {
  roomInstanceId: number
  roomNumber: string
  slotDate: string
  status: string
  bookingRoomId?: number | null
  maintenanceBlockId?: number | null
}

// ==================== ROOM SLOT BATCH UPDATE (RACK VIEW) ====================
export type RackBatchSelectableStatus =
  | 'READY'
  | 'DIRTY'
  | 'CLEANING'
  | 'MAINTENANCE'
  | 'BLOCKED'

export interface RoomSlotCellKeyDto {
  roomInstanceId: number
  slotDate: string
}

export interface RoomSlotBatchStatusRequest {
  hotelId: number
  targetStatus: RackBatchSelectableStatus
  cells: RoomSlotCellKeyDto[]
  reason?: string
}

export interface RoomSlotBatchStatusResponse {
  updatedCount: number
  affectedRoomIds: number[]
  targetStatus: string
  updatedSlots: RoomSlotTimelineDto[]
}



