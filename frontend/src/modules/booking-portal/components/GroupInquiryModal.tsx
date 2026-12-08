import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Users,
  Building2,
  CalendarCheck2,
  Receipt,
  ShieldCheck,
  CheckCircle2,
  ArrowLeft,
  Send,
  Info,
  ChevronDown,
  Search,
  Plus,
  Trash2,
} from 'lucide-react';
import { Modal } from '../../../core/components/ui/Modal';
import Button from '../../../core/components/ui/Button';
import DateInput from '../../../core/components/ui/DateInput';
import { apiClient } from '../../../core/api/client';
import { isValidVietnamesePhone } from '../../../core/utils/phone';
import { groupBookingService } from '../../booking/services/groupBooking.service';
import type { InquiryRoomTypeItemRequest } from '../../booking/types/groupBooking.types';

export interface GroupHotelOption {
  id: number;
  name: string;
}

interface PublicAgePolicyItem {
  guestType: 'ADULT' | 'CHILD' | 'INFANT' | string;
  minAge: number;
  maxAge: number;
}

interface PublicHotelRoomTypeItem {
  id: number;
  roomTypeName: string;
  basePrice?: number;
  maxAdults?: number;
  maxChildren?: number;
}

export interface GroupInquiryModalProps {
  isOpen: boolean;
  onClose: () => void;
  initialRoomsCount: number;
  onSwitchToFit: () => void;
  hotelId?: number;
  hotelName?: string;
  hotels?: GroupHotelOption[];
  checkInDate?: string;
  checkOutDate?: string;
}

export const GroupInquiryModal: React.FC<GroupInquiryModalProps> = ({
  isOpen,
  onClose,
  initialRoomsCount,
  onSwitchToFit,
  hotelId = 1,
  hotelName = 'Hệ thống Khách sạn Grand',
  hotels = [],
  checkInDate,
  checkOutDate,
}) => {
  const [companyName, setCompanyName] = useState('');
  const [contactName, setContactName] = useState('');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [roomsCount, setRoomsCount] = useState<number | ''>(initialRoomsCount >= 6 ? initialRoomsCount : 6);
  const [inquiryCheckIn, setInquiryCheckIn] = useState<string>(
    () => checkInDate || new Date().toISOString().split('T')[0]
  );
  const [inquiryCheckOut, setInquiryCheckOut] = useState<string>(
    () => checkOutDate || new Date(Date.now() + 86400000).toISOString().split('T')[0]
  );
  const [hotelAvailableRooms, setHotelAvailableRooms] = useState<number | null>(null);
  const [adultsCount, setAdultsCount] = useState<number>(1);
  const [childrenCount, setChildrenCount] = useState<number>(0);
  const [infantsCount, setInfantsCount] = useState<number>(0);
  const [agePolicies, setAgePolicies] = useState<PublicAgePolicyItem[]>([]);
  const [roomTypeOptions, setRoomTypeOptions] = useState<PublicHotelRoomTypeItem[]>([]);
  const [requestedRoomTypes, setRequestedRoomTypes] = useState<InquiryRoomTypeItemRequest[]>([]);
  const [selectedHotelId, setSelectedHotelId] = useState<number>(hotelId);
  const [hotelQuery, setHotelQuery] = useState<string>(hotelName);
  const [isHotelDropdownOpen, setIsHotelDropdownOpen] = useState(false);
  const hotelDropdownRef = useRef<HTMLDivElement>(null);
  const [notes, setNotes] = useState('');
  const [estimatedBudget, setEstimatedBudget] = useState('');
  const [isSubmitted, setIsSubmitted] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [generatedInquiryNumber, setGeneratedInquiryNumber] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const hotelOptions = useMemo<GroupHotelOption[]>(() => {
    const map = new Map<number, GroupHotelOption>();
    hotels.forEach((h) => map.set(h.id, h));
    if (hotelId && !map.has(hotelId)) {
      map.set(hotelId, { id: hotelId, name: hotelName });
    }
    return Array.from(map.values());
  }, [hotels, hotelId, hotelName]);

  const selectedHotelName =
    hotelOptions.find((h) => h.id === selectedHotelId)?.name || hotelName;

  const filteredHotels = useMemo(() => {
    const q = hotelQuery.trim().toLowerCase();
    if (!q || q === selectedHotelName.toLowerCase()) {
      return hotelOptions;
    }
    return hotelOptions.filter((h) => h.name.toLowerCase().includes(q));
  }, [hotelOptions, hotelQuery, selectedHotelName]);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    Promise.resolve().then(() => {
      if (cancelled) return;
      setSelectedHotelId(hotelId);
      setHotelQuery(hotelName);
      setIsHotelDropdownOpen(false);
      if (checkInDate) setInquiryCheckIn(checkInDate);
      if (checkOutDate) setInquiryCheckOut(checkOutDate);
    });
    return () => {
      cancelled = true;
    };
  }, [isOpen, hotelId, hotelName, checkInDate, checkOutDate]);

  useEffect(() => {
    let cancelled = false;
    if (!isOpen || !selectedHotelId || !inquiryCheckIn || !inquiryCheckOut || inquiryCheckOut <= inquiryCheckIn) {
      Promise.resolve().then(() => {
        if (!cancelled) setHotelAvailableRooms(null);
      });
      return () => {
        cancelled = true;
      };
    }
    apiClient
      .get<number>('/api/v1/public/availability/hotel-summary', {
        params: {
          hotelId: selectedHotelId,
          startDate: inquiryCheckIn,
          endDate: inquiryCheckOut,
        },
      })
      .then((res) => {
        if (!cancelled) {
          setHotelAvailableRooms(typeof res.result === 'number' ? res.result : null);
        }
      })
      .catch(() => {
        if (!cancelled) setHotelAvailableRooms(null);
      });
    return () => {
      cancelled = true;
    };
  }, [isOpen, selectedHotelId, inquiryCheckIn, inquiryCheckOut]);

  useEffect(() => {
    if (!isOpen || !selectedHotelId) return;
    let cancelled = false;

    const loadHotelMetadata = async () => {
      try {
        const [ageRes, roomTypesRes] = await Promise.all([
          apiClient.get<PublicAgePolicyItem[]>('/api/v1/public/pricing/age-policies/effective', {
            params: { hotelId: selectedHotelId },
          }),
          apiClient.get<PublicHotelRoomTypeItem[]>('/api/v1/public/hotel-room-types', {
            params: { hotelId: selectedHotelId },
          }),
        ]);
        if (cancelled) return;
        setAgePolicies(ageRes.result || []);
        setRoomTypeOptions(roomTypesRes.result || []);
      } catch (err) {
        if (!cancelled) {
          console.error('Không thể tải chính sách độ tuổi / hạng phòng của khách sạn:', err);
          setAgePolicies([]);
          setRoomTypeOptions([]);
        }
      }
    };

    loadHotelMetadata();
    return () => {
      cancelled = true;
    };
  }, [isOpen, selectedHotelId]);

  const formatAgeRangeLabel = (guestType: 'ADULT' | 'CHILD' | 'INFANT', defaultLabel: string) => {
    const policy = agePolicies.find((p) => p.guestType === guestType);
    if (!policy) return defaultLabel;
    if (guestType === 'ADULT' && policy.maxAge >= 99) {
      return `${defaultLabel} (≥ ${policy.minAge} tuổi)`;
    }
    return `${defaultLabel} (${policy.minAge}–${policy.maxAge} tuổi)`;
  };

  const totalGuestsCount = adultsCount + childrenCount + infantsCount;
  const allocatedRoomsTotal = requestedRoomTypes.reduce((sum, item) => sum + (item.requestedRooms || 0), 0);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (hotelDropdownRef.current && !hotelDropdownRef.current.contains(event.target as Node)) {
        setIsHotelDropdownOpen(false);
        setHotelQuery(selectedHotelName);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [selectedHotelName]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!contactName.trim() || !phone.trim()) return;
    if (!isValidVietnamesePhone(phone.trim())) {
      alert('Số điện thoại không đúng định dạng (Ví dụ: 0912345678 hoặc 02466668888)');
      return;
    }

    const validRoomsCount = Math.min(200, Math.max(6, Number(roomsCount) || 6));
    setRoomsCount(validRoomsCount);

    if (hotelAvailableRooms !== null && validRoomsCount > hotelAvailableRooms) {
      setSubmitError(
        `Khách sạn chỉ còn tối đa ${hotelAvailableRooms} phòng trống từ ${inquiryCheckIn} đến ${inquiryCheckOut} (yêu cầu ${validRoomsCount} phòng).`
      );
      return;
    }

    const validAdults = Math.max(1, Number(adultsCount) || 1);
    const validChildren = Math.max(0, Number(childrenCount) || 0);
    const validInfants = Math.max(0, Number(infantsCount) || 0);
    const computedTotalGuests = validAdults + validChildren + validInfants;

    const cleanRoomTypes = requestedRoomTypes.filter(
      (rt) => rt.hotelRoomTypeId > 0 && rt.requestedRooms > 0
    );
    const totalRequestedByType = cleanRoomTypes.reduce((sum, rt) => sum + rt.requestedRooms, 0);
    if (cleanRoomTypes.length > 0 && totalRequestedByType !== validRoomsCount) {
      setSubmitError(
        `Khi đã chọn cơ cấu hạng phòng, tổng số phòng phân bổ (${totalRequestedByType}) phải bằng đúng Số lượng phòng dự kiến (${validRoomsCount}).`
      );
      return;
    }

    const parsedBudget = estimatedBudget.trim() ? Number(estimatedBudget.trim()) : undefined;
    if (parsedBudget !== undefined && (Number.isNaN(parsedBudget) || parsedBudget < 0)) {
      setSubmitError('Ngân sách dự kiến không hợp lệ.');
      return;
    }

    setIsSubmitting(true);
    setSubmitError(null);
    try {
      const today = new Date().toISOString().split('T')[0];
      const tomorrow = new Date(Date.now() + 86400000).toISOString().split('T')[0];

      const res = await groupBookingService.submitPublicInquiry({
        hotelId: selectedHotelId || 1,
        companyName: companyName.trim() || `Đoàn khách ${contactName.trim()}`,
        contactName: contactName.trim(),
        contactPhone: phone.trim(),
        contactEmail: email.trim() || `inquiry-${Date.now()}@guest.local`,
        checkInDate: inquiryCheckIn || today,
        checkOutDate: inquiryCheckOut || tomorrow,
        totalRooms: validRoomsCount,
        totalGuests: computedTotalGuests,
        adultsCount: validAdults,
        childrenCount: validChildren,
        infantsCount: validInfants,
        estimatedBudget: parsedBudget && parsedBudget > 0 ? parsedBudget : undefined,
        specialRequests: notes.trim() || undefined,
        requestedRoomTypes: cleanRoomTypes,
      });

      if (res.result) {
        setGeneratedInquiryNumber(res.result.inquiryNumber);
      }
      setIsSubmitted(true);
    } catch (err: unknown) {
      console.error('Lỗi khi gửi yêu cầu báo giá đoàn:', err);
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể gửi yêu cầu báo giá. Vui lòng kiểm tra lại thông tin.';
      setSubmitError(msg);
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReset = () => {
    setIsSubmitted(false);
    onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Quy Định Đặt Phòng Khách Đoàn (GIT Inquiry)"
      description="Yêu cầu đặt từ 6 phòng trở lên thuộc chính sách Khách đoàn (Group Inclusive Tour)."
      maxWidth="2xl"
    >
      {isSubmitted ? (
        <div className="py-6 text-center space-y-4">
          <div className="w-16 h-16 bg-emerald-100 text-emerald-600 rounded-full flex items-center justify-center mx-auto shadow-sm">
            <CheckCircle2 className="w-10 h-10" />
          </div>
          <div className="space-y-1.5">
            <h3 className="text-xl font-extrabold text-neutral-900">
              Đã Tiếp Nhận Yêu Cầu Báo Giá Đoàn!
            </h3>
            {generatedInquiryNumber && (
              <div className="inline-block px-3 py-1 bg-red-100 text-red-700 font-mono font-bold text-xs rounded-full border border-red-200">
                Mã yêu cầu: #{generatedInquiryNumber}
              </div>
            )}
            <p className="text-sm text-neutral-600 max-w-md mx-auto leading-relaxed">
              Cảm ơn Quý khách <span className="font-bold text-neutral-800">{contactName}</span>. Bộ phận Kinh doanh Khách sạn sẽ trực tiếp liên hệ qua số điện thoại <span className="font-bold text-red-600">{phone}</span> trong vòng 2 giờ làm việc để gửi bảng chào giá ưu đãi và hợp đồng giữ phòng.
            </p>
          </div>

          <div className="bg-neutral-50 border border-neutral-200 rounded-2xl p-4 text-left text-xs space-y-1.5 max-w-md mx-auto mt-4 text-neutral-700">
            <div className="font-bold text-neutral-900 flex items-center gap-1.5 text-sm mb-2">
              <Building2 className="w-4 h-4 text-red-600" />
              <span>Tóm tắt nhu cầu đoàn:</span>
            </div>
            <div>• <span className="font-medium">Khách sạn:</span> {selectedHotelName}</div>
            {inquiryCheckIn && inquiryCheckOut && (
              <div>• <span className="font-medium">Thời gian:</span> {inquiryCheckIn} → {inquiryCheckOut}</div>
            )}
            <div>• <span className="font-medium">Số lượng phòng:</span> {roomsCount} phòng</div>
            <div>
              • <span className="font-medium">Số lượng khách:</span> {totalGuestsCount} khách ({adultsCount} người lớn
              {childrenCount > 0 ? `, ${childrenCount} trẻ em` : ''}
              {infantsCount > 0 ? `, ${infantsCount} em bé` : ''})
            </div>
            {companyName && <div>• <span className="font-medium">Đơn vị:</span> {companyName}</div>}
          </div>

          <div className="pt-4">
            <Button onClick={handleReset} className="w-full sm:w-auto px-8 h-11 font-bold">
              Đã hiểu & Đóng
            </Button>
          </div>
        </div>
      ) : (
        <div className="space-y-5 text-left">
          {/* Policy Highlight Box */}
          <div className="bg-red-50/80 border border-red-200 rounded-2xl p-4 space-y-2.5">
            <div className="flex items-center gap-2 text-red-700 font-extrabold text-sm">
              <Info className="w-4 h-4 shrink-0 text-red-600" />
              <span>Quyền Lợi & Chính Sách Khách Đoàn (Từ 6 Phòng Trở Lên)</span>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-xs text-neutral-700">
              <div className="flex items-start gap-2">
                <ShieldCheck className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                <span><strong className="text-neutral-900">Chiết khấu hợp đồng:</strong> Hưởng mức giá ưu đãi dành riêng cho đoàn công ty/du lịch.</span>
              </div>
              <div className="flex items-start gap-2">
                <CalendarCheck2 className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                <span><strong className="text-neutral-900">Giữ phòng độc quyền:</strong> Khóa Room Block cố định đến hạn Cut-off Date, chống trùng phòng.</span>
              </div>
              <div className="flex items-start gap-2">
                <Receipt className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                <span><strong className="text-neutral-900">Quy định đặt cọc:</strong> Yêu cầu thanh toán trước 50% giá trị hợp đồng để xác nhận đoàn.</span>
              </div>
              <div className="flex items-start gap-2">
                <Users className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                <span><strong className="text-neutral-900">Hóa đơn & Quyết toán:</strong> Hỗ trợ Master Folio, xuất hóa đơn VAT và dịch vụ tiệc/hội nghị.</span>
              </div>
            </div>
          </div>

          {/* Inquiry Form */}
          <form onSubmit={handleSubmit} className="space-y-3.5">
            {submitError && (
              <div className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs font-semibold rounded-xl">
                {submitError}
              </div>
            )}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Người đại diện liên hệ *
                </label>
                <input
                  type="text"
                  required
                  value={contactName}
                  onChange={(e) => setContactName(e.target.value)}
                  placeholder="Họ và tên người phụ trách"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Số điện thoại di động *
                </label>
                <input
                  type="tel"
                  required
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="09xx xxx xxx"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Email nhận báo giá
                </label>
                <input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="email@congty.com"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Tên công ty / Cơ quan / Đoàn
                </label>
                <input
                  type="text"
                  value={companyName}
                  onChange={(e) => setCompanyName(e.target.value)}
                  placeholder="Công ty CP Du Lịch..."
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Số lượng phòng dự kiến *
                </label>
                <input
                  type="number"
                  min={6}
                  max={200}
                  required
                  value={roomsCount}
                  onChange={(e) => {
                    const raw = e.target.value;
                    if (raw === '') {
                      setRoomsCount('');
                      return;
                    }
                    const parsed = parseInt(raw, 10);
                    if (!Number.isNaN(parsed)) {
                      setRoomsCount(parsed);
                    }
                  }}
                  onBlur={() => {
                    setRoomsCount(Math.min(200, Math.max(6, Number(roomsCount) || 6)));
                  }}
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm font-bold text-red-600 focus:ring-2 focus:ring-red-600 focus:outline-none"
                />
                {hotelAvailableRooms !== null && (
                  <p
                    className={`text-[11px] mt-1 font-medium ${
                      (Number(roomsCount) || 0) > hotelAvailableRooms
                        ? 'text-red-600 font-semibold'
                        : 'text-emerald-700'
                    }`}
                  >
                    {(Number(roomsCount) || 0) > hotelAvailableRooms
                      ? `Vượt quá quỹ phòng trống (chỉ còn tối đa ${hotelAvailableRooms} phòng)`
                      : `Khách sạn còn tối đa ${hotelAvailableRooms} phòng trống`}
                  </p>
                )}
              </div>

              <div ref={hotelDropdownRef} className="relative">
                <label className="block text-xs font-bold text-neutral-700 mb-1">
                  Khách sạn dự kiến
                </label>
                <div className="relative">
                  <Search className="w-4 h-4 text-neutral-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <input
                    type="text"
                    value={hotelQuery}
                    onFocus={() => setIsHotelDropdownOpen(true)}
                    onChange={(e) => {
                      setHotelQuery(e.target.value);
                      setIsHotelDropdownOpen(true);
                    }}
                    placeholder="Tìm kiếm khách sạn..."
                    className="w-full h-11 pl-9 pr-9 border border-neutral-300 bg-white rounded-xl text-sm text-neutral-800 font-medium focus:ring-2 focus:ring-red-600 focus:outline-none"
                  />
                  <button
                    type="button"
                    aria-label="Mở danh sách khách sạn"
                    onClick={() => setIsHotelDropdownOpen((prev) => !prev)}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-neutral-400 hover:text-neutral-700 cursor-pointer"
                  >
                    <ChevronDown className={`w-4 h-4 transition-transform ${isHotelDropdownOpen ? 'rotate-180' : ''}`} />
                  </button>
                </div>

                {isHotelDropdownOpen && (
                  <div className="absolute z-50 mt-1.5 w-full max-h-48 overflow-y-auto bg-white border border-neutral-200 rounded-xl shadow-lg py-1">
                    {filteredHotels.length > 0 ? (
                      filteredHotels.map((h) => (
                        <button
                          key={h.id}
                          type="button"
                          onClick={() => {
                            if (h.id !== selectedHotelId) {
                              setRequestedRoomTypes([]);
                            }
                            setSelectedHotelId(h.id);
                            setHotelQuery(h.name);
                            setIsHotelDropdownOpen(false);
                          }}
                          className={`w-full text-left px-3.5 py-2 text-sm flex items-center justify-between hover:bg-red-50 transition-colors cursor-pointer ${
                            h.id === selectedHotelId ? 'bg-red-50/70 text-red-600 font-semibold' : 'text-neutral-700'
                          }`}
                        >
                          <span className="truncate">{h.name}</span>
                        </button>
                      ))
                    ) : (
                      <div className="px-3.5 py-2.5 text-xs text-neutral-500">
                        Không tìm thấy khách sạn phù hợp
                      </div>
                    )}
                  </div>
                )}
              </div>

              <div>
                <DateInput
                  label="Ngày nhận phòng *"
                  required
                  value={inquiryCheckIn}
                  onChange={(val) => {
                    setInquiryCheckIn(val);
                    if (val && inquiryCheckOut && inquiryCheckOut <= val) {
                      const next = new Date(val);
                      next.setDate(next.getDate() + 1);
                      setInquiryCheckOut(next.toISOString().split('T')[0]);
                    }
                  }}
                />
              </div>

              <div>
                <DateInput
                  label="Ngày trả phòng *"
                  required
                  min={inquiryCheckIn}
                  value={inquiryCheckOut}
                  onChange={setInquiryCheckOut}
                />
              </div>
            </div>

            {/* Số lượng khách theo độ tuổi của khách sạn */}
            <div className="bg-neutral-50 border border-neutral-200 rounded-2xl p-3.5 space-y-2.5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-bold text-neutral-800">
                  Số lượng khách dự kiến theo chính sách độ tuổi
                </span>
                <span className="text-xs font-bold text-red-600">
                  Tổng: {totalGuestsCount} khách
                </span>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                <div>
                  <label className="block text-[11px] font-semibold text-neutral-600 mb-1">
                    {formatAgeRangeLabel('ADULT', 'Người lớn')} *
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={1000}
                    required
                    value={adultsCount}
                    onChange={(e) => setAdultsCount(Math.max(1, parseInt(e.target.value, 10) || 1))}
                    className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-sm font-semibold text-neutral-900 focus:ring-2 focus:ring-red-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-semibold text-neutral-600 mb-1">
                    {formatAgeRangeLabel('CHILD', 'Trẻ em')}
                  </label>
                  <input
                    type="number"
                    min={0}
                    max={500}
                    value={childrenCount}
                    onChange={(e) => setChildrenCount(Math.max(0, parseInt(e.target.value, 10) || 0))}
                    className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-sm font-semibold text-neutral-900 focus:ring-2 focus:ring-red-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-semibold text-neutral-600 mb-1">
                    {formatAgeRangeLabel('INFANT', 'Em bé')}
                  </label>
                  <input
                    type="number"
                    min={0}
                    max={200}
                    value={infantsCount}
                    onChange={(e) => setInfantsCount(Math.max(0, parseInt(e.target.value, 10) || 0))}
                    className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-sm font-semibold text-neutral-900 focus:ring-2 focus:ring-red-600 focus:outline-none"
                  />
                </div>
              </div>
              <p className="text-[11px] text-neutral-500">
                * Chi tiết danh sách từng khách theo phòng (CCCD/Hộ chiếu) sẽ được cập nhật ở bước Rooming List sau khi xác nhận hợp đồng.
              </p>
            </div>

            {/* Cơ cấu hạng phòng dự kiến (tùy chọn) */}
            {roomTypeOptions.length > 0 && (
              <div className="bg-neutral-50 border border-neutral-200 rounded-2xl p-3.5 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <span className="text-xs font-bold text-neutral-800 block">
                      Cơ cấu hạng phòng mong muốn (tùy chọn)
                    </span>
                    <span className="text-[11px] text-neutral-500">
                      Đã chọn: {allocatedRoomsTotal}/{Number(roomsCount) || 6} phòng
                    </span>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      const usedIds = new Set(requestedRoomTypes.map((r) => r.hotelRoomTypeId));
                      const nextOption = roomTypeOptions.find((opt) => !usedIds.has(opt.id)) || roomTypeOptions[0];
                      if (!nextOption) return;
                      const remaining = Math.max(1, (Number(roomsCount) || 6) - allocatedRoomsTotal);
                      setRequestedRoomTypes((prev) => [
                        ...prev,
                        { hotelRoomTypeId: nextOption.id, requestedRooms: remaining },
                      ]);
                    }}
                    disabled={requestedRoomTypes.length >= roomTypeOptions.length}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-bold text-red-600 bg-red-50 hover:bg-red-100 disabled:opacity-40 rounded-lg transition-colors cursor-pointer"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    Thêm hạng phòng
                  </button>
                </div>

                {requestedRoomTypes.length > 0 && (
                  <div className="space-y-2">
                    {requestedRoomTypes.map((item, idx) => (
                      <div key={idx} className="flex items-center gap-2">
                        <select
                          value={item.hotelRoomTypeId}
                          onChange={(e) => {
                            const nextId = Number(e.target.value);
                            setRequestedRoomTypes((prev) =>
                              prev.map((row, i) => (i === idx ? { ...row, hotelRoomTypeId: nextId } : row))
                            );
                          }}
                          className="flex-1 h-10 px-3 bg-white border border-neutral-300 rounded-xl text-xs font-medium text-neutral-800 focus:ring-2 focus:ring-red-600 focus:outline-none"
                        >
                          {roomTypeOptions.map((opt) => (
                            <option key={opt.id} value={opt.id}>
                              {opt.roomTypeName}
                            </option>
                          ))}
                        </select>
                        <input
                          type="number"
                          min={1}
                          max={200}
                          value={item.requestedRooms}
                          onChange={(e) => {
                            const qty = Math.max(1, parseInt(e.target.value, 10) || 1);
                            setRequestedRoomTypes((prev) =>
                              prev.map((row, i) => (i === idx ? { ...row, requestedRooms: qty } : row))
                            );
                          }}
                          className="w-24 h-10 px-3 bg-white border border-neutral-300 rounded-xl text-xs font-bold text-neutral-900 focus:ring-2 focus:ring-red-600 focus:outline-none"
                        />
                        <button
                          type="button"
                          aria-label="Xóa hạng phòng"
                          onClick={() =>
                            setRequestedRoomTypes((prev) => prev.filter((_, i) => i !== idx))
                          }
                          className="p-2 text-neutral-400 hover:text-red-600 rounded-lg cursor-pointer"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

            <div>
              <label className="block text-xs font-bold text-neutral-700 mb-1">
                Ngân sách dự kiến (VNĐ) <span className="font-normal text-neutral-400">(tùy chọn)</span>
              </label>
              <input
                type="number"
                min={0}
                step={100000}
                value={estimatedBudget}
                onChange={(e) => setEstimatedBudget(e.target.value)}
                placeholder="Ví dụ: 50000000"
                className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
              />
            </div>

            <div>
              <label className="block text-xs font-bold text-neutral-700 mb-1">
                Yêu cầu bổ sung (Ăn uống, Hội thảo, Xe đưa đón...)
              </label>
              <textarea
                rows={2}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Ví dụ: Cần 1 phòng họp 50 người, tiệc gala tối ngày nhận phòng..."
                className="w-full p-3 border border-neutral-300 rounded-xl text-sm focus:ring-2 focus:ring-red-600 focus:outline-none"
              />
            </div>

            {/* Action Buttons */}
            <div className="flex flex-col-reverse sm:flex-row items-center justify-between gap-3 pt-3 border-t border-neutral-100">
              <button
                type="button"
                onClick={onSwitchToFit}
                className="w-full sm:w-auto h-11 px-4 text-xs font-bold text-neutral-600 hover:text-neutral-900 hover:bg-neutral-100 rounded-xl transition-colors flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <ArrowLeft className="w-4 h-4" />
                <span>Quay lại đặt khách lẻ (Tối đa 5 phòng)</span>
              </button>

              <Button
                type="submit"
                disabled={isSubmitting}
                className="w-full sm:w-auto h-11 px-6 font-bold flex items-center justify-center gap-2 shadow-sm"
              >
                <Send className="w-4 h-4" />
                <span>{isSubmitting ? 'Đang gửi...' : 'Gửi Yêu Cầu Báo Giá Đoàn'}</span>
              </Button>
            </div>
          </form>
        </div>
      )}
    </Modal>
  );
};

