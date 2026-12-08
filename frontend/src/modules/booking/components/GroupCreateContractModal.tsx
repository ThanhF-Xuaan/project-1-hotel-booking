import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  X,
  Building2,
  Calendar,
  Users,
  BedDouble,
  DollarSign,
  AlertCircle,
  Plus,
  Trash2,
  Loader2,
  Search,
  PenTool,
  ChevronDown,
} from 'lucide-react';
import { groupBookingService, type CompanyOption } from '../services/groupBooking.service';
import { hotelService } from '../../organization/services/hotel.service';
import { staffService, type StaffDto } from '../../organization/services/staff.service';
import { hotelRoomTypeService } from '../../inventory/services/hotelRoomType.service';
import type { HotelRoomTypeDto } from '../../inventory/types/inventory.types';
import type {
  GroupContractCreateRequest,
  GroupContractQuoteResponse,
  GroupInquiryResponse,
  NightlyVatBreakdownItem,
} from '../types/groupBooking.types';
import { Select } from '../../../core/components/ui/Select';
import DateInput from '../../../core/components/ui/DateInput';
import { apiClient } from '../../../core/api/client';
import { cn } from '../../../core/utils/cn';

export interface GroupCreateContractModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (dto: GroupContractCreateRequest, staffId?: number) => Promise<void>;
  hotelList?: { id: number; name: string }[];
  prefillInquiry?: GroupInquiryResponse | null;
}

interface RoomTypeItem {
  id: number;
  name: string;
  basePrice: number;
  totalQuantity: number;
  taxCategoryId?: number;
}

interface RoomAvailabilityItemDto {
  hotelRoomTypeId: number;
  date: string;
  availableCount?: number;
}

const addDaysIso = (isoDate: string, delta: number): string => {
  const parts = isoDate.split('-').map(Number);
  if (parts.length !== 3 || parts.some((n) => Number.isNaN(n))) return isoDate;
  const dt = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2] + delta));
  return dt.toISOString().split('T')[0];
};

const getInitialDates = () => {
  const today = new Date();
  const defCheckIn = new Date(today.getTime() + 7 * 86400000).toISOString().split('T')[0];
  const defCheckOut = new Date(today.getTime() + 10 * 86400000).toISOString().split('T')[0];
  return { defCheckIn, defCheckOut };
};

const createDefaultRoomBlock = (roomTypes: RoomTypeItem[]) => {
  if (roomTypes.length > 0) {
    return [
      {
        hotelRoomTypeId: roomTypes[0].id,
        roomTypeName: roomTypes[0].name,
        blockedRooms: 6,
        negotiatedRatePerNight: roomTypes[0].basePrice,
      },
    ];
  }
  return [
    {
      hotelRoomTypeId: 1,
      roomTypeName: 'Standard Room',
      blockedRooms: 6,
      negotiatedRatePerNight: 1200000,
    },
  ];
};

export const GroupCreateContractModal: React.FC<GroupCreateContractModalProps> = ({
  isOpen,
  onClose,
  onSubmit,
  hotelList,
  prefillInquiry,
}) => {
  // Mode selection: NEW (nhập mới trực tiếp - Cách 2) | EXISTING (chọn từ danh bạ có sẵn)
  const [companyMode, setCompanyMode] = useState<'NEW' | 'EXISTING'>('NEW');

  // New company form state (Cách 2)
  const [newCompanyName, setNewCompanyName] = useState('');
  const [newCompanyTaxCode, setNewCompanyTaxCode] = useState('');
  const [newCompanyAddress, setNewCompanyAddress] = useState('');
  const [newContactPhone, setNewContactPhone] = useState('');
  const [newContactEmail, setNewContactEmail] = useState('');

  // Existing companies state
  const [companies, setCompanies] = useState<CompanyOption[]>([]);
  const [selectedCompanyId, setSelectedCompanyId] = useState<number>(0);
  const [isLoadingCompanies, setIsLoadingCompanies] = useState(false);
  const [isCompanyComboboxOpen, setIsCompanyComboboxOpen] = useState(false);
  const companyComboboxRef = useRef<HTMLDivElement>(null);

  // Common contract fields
  const [fetchedHotels, setFetchedHotels] = useState<{ id: number; name: string }[]>([]);
  const [isLoadingHotels, setIsLoadingHotels] = useState(false);
  const baseHotels = fetchedHotels.length > 0 ? fetchedHotels : (hotelList && hotelList.length > 0 ? hotelList : []);
  const displayHotels =
    prefillInquiry?.hotelId && !baseHotels.some((h) => h.id === prefillInquiry.hotelId)
      ? [{ id: prefillInquiry.hotelId, name: prefillInquiry.hotelName || `Khách sạn #${prefillInquiry.hotelId}` }, ...baseHotels]
      : baseHotels;
  const [hotelId, setHotelId] = useState<number>(0);
  const effectiveHotelId = displayHotels.some((h) => h.id === hotelId)
    ? hotelId
    : (prefillInquiry?.hotelId || displayHotels[0]?.id || 1);
  const [availableRoomTypes, setAvailableRoomTypes] = useState<RoomTypeItem[]>([]);
  const [isLoadingRoomTypes, setIsLoadingRoomTypes] = useState(false);
  const [roomAvailabilityMap, setRoomAvailabilityMap] = useState<Record<number, number>>({});
  const [isLoadingAvailability, setIsLoadingAvailability] = useState(false);
  const [vatRate, setVatRate] = useState<number>(10);
  const [contractQuote, setContractQuote] = useState<GroupContractQuoteResponse | null>(null);
  const [isLoadingQuote, setIsLoadingQuote] = useState(false);

  // Staff / Employee handling
  const [staffs, setStaffs] = useState<StaffDto[]>([]);
  const [selectedStaffId, setSelectedStaffId] = useState<number | ''>('');
  const [isLoadingStaffs, setIsLoadingStaffs] = useState(false);

  // Lazy fetch staff list from DB on user click
  const loadStaffs = useCallback(async () => {
    if (staffs.length > 0 || isLoadingStaffs) return;
    setIsLoadingStaffs(true);
    try {
      const res = await staffService.filter({ page: 0, pageSize: 100 });
      const list = res.result?.content || [];
      setStaffs(list);
      if (list.length > 0 && !selectedStaffId) {
        setSelectedStaffId(list[0].id);
      }
    } catch (err: unknown) {
      console.warn('Lỗi khi tải danh sách nhân viên từ DB:', err);
    } finally {
      setIsLoadingStaffs(false);
    }
  }, [staffs.length, isLoadingStaffs, selectedStaffId]);

  // Lazy fetch hotel list when user clicks on "Khách sạn tiếp nhận" dropdown
  const loadHotels = useCallback(async () => {
    if (displayHotels.length > 0 || isLoadingHotels) return;
    setIsLoadingHotels(true);
    try {
      const res = await hotelService.filter({ page: 0, pageSize: 100 });
      const list = (res.result?.content || []).map((h) => ({
        id: h.id,
        name: h.name || `Khách sạn #${h.id}`,
      }));
      setFetchedHotels(list);
      if (list.length > 0 && !hotelId) {
        setHotelId(list[0].id);
      }
    } catch (err: unknown) {
      console.warn('Lỗi khi tải danh sách khách sạn tiếp nhận:', err);
    } finally {
      setIsLoadingHotels(false);
    }
  }, [displayHotels.length, isLoadingHotels, hotelId]);

  const [groupName, setGroupName] = useState('');
  const [companyLegalRep, setCompanyLegalRep] = useState('');
  const [signerName, setSignerName] = useState('');
  const [signerTitle, setSignerTitle] = useState('Đại diện ký kết');

  const initialDates = getInitialDates();
  const [checkInDate, setCheckInDate] = useState(initialDates.defCheckIn);
  const [checkOutDate, setCheckOutDate] = useState(initialDates.defCheckOut);
  const [totalGuests, setTotalGuests] = useState(12);

  const [blocks, setBlocks] = useState<
    { hotelRoomTypeId: number; roomTypeName: string; blockedRooms: number; negotiatedRatePerNight: number }[]
  >([]);

  const [specialRequests, setSpecialRequests] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const clearFieldError = (fieldName: string) => {
    setFieldErrors((prev) => {
      if (!prev[fieldName]) return prev;
      const copy = { ...prev };
      delete copy[fieldName];
      return copy;
    });
    if (error) setError(null);
  };

  const resetForm = useCallback(() => {
    const { defCheckIn, defCheckOut } = getInitialDates();
    setCompanyMode('NEW');
    setNewCompanyName('');
    setNewCompanyTaxCode('');
    setNewCompanyAddress('');
    setNewContactPhone('');
    setNewContactEmail('');
    setSelectedCompanyId(0);
    setHotelId(0);
    setSelectedStaffId('');
    setGroupName('');
    setCompanyLegalRep('');
    setSignerName('');
    setSignerTitle('Đại diện ký kết');
    setCheckInDate(defCheckIn);
    setCheckOutDate(defCheckOut);
    setTotalGuests(12);
    setRoomAvailabilityMap({});
    setContractQuote(null);
    setBlocks(createDefaultRoomBlock(availableRoomTypes));
    setSpecialRequests('');
    setIsSubmitting(false);
    setError(null);
    setFieldErrors({});
  }, [availableRoomTypes]);

  const handleClose = useCallback(() => {
    resetForm();
    onClose();
  }, [resetForm, onClose]);

  const isFirstRender = useRef(true);
  const prevIsOpen = useRef(isOpen);

  useEffect(() => {
    if (isFirstRender.current) {
      isFirstRender.current = false;
      return;
    }
    if (!isOpen || (isOpen && !prevIsOpen.current)) {
      resetForm();
    }
    prevIsOpen.current = isOpen;
  }, [isOpen, resetForm]);

  useEffect(() => {
    if (!isOpen || !prefillInquiry) return;
    let cancelled = false;
    Promise.resolve().then(() => {
      if (cancelled) return;
      setNewCompanyName(prefillInquiry.companyName || '');
      setNewCompanyTaxCode(prefillInquiry.taxCode || '');
      setNewContactPhone(prefillInquiry.contactPhone || '');
      setNewContactEmail(prefillInquiry.contactEmail || '');
      setGroupName(`Đoàn ${prefillInquiry.companyName}`);
      setCompanyLegalRep(prefillInquiry.contactName || '');
      setSignerName(prefillInquiry.contactName || '');
      if (prefillInquiry.hotelId) setHotelId(prefillInquiry.hotelId);
      if (prefillInquiry.checkInDate) setCheckInDate(prefillInquiry.checkInDate);
      if (prefillInquiry.checkOutDate) setCheckOutDate(prefillInquiry.checkOutDate);
      if (prefillInquiry.totalGuests) setTotalGuests(prefillInquiry.totalGuests);
      if (prefillInquiry.specialRequests) setSpecialRequests(prefillInquiry.specialRequests);

      const inqCompName = prefillInquiry.companyName.trim().toLowerCase();
      const matched =
        companies.find(
          (c) =>
            (prefillInquiry.taxCode && c.taxCode && c.taxCode.trim() === prefillInquiry.taxCode.trim()) ||
            c.companyName.trim().toLowerCase() === inqCompName
        ) ||
        companies.find((c) => {
          const cName = c.companyName.trim().toLowerCase();
          return cName.includes(inqCompName) || inqCompName.includes(cName);
        });
      if (matched) {
        setSelectedCompanyId(matched.id);
        setNewCompanyName(matched.companyName);
        setNewCompanyTaxCode(matched.taxCode || '');
        if (matched.address) setNewCompanyAddress(matched.address);
      } else {
        setSelectedCompanyId(0);
      }
      setCompanyMode('NEW');
    });
    return () => {
      cancelled = true;
    };
  }, [isOpen, prefillInquiry, companies]);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (companyComboboxRef.current && !companyComboboxRef.current.contains(event.target as Node)) {
        setIsCompanyComboboxOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    Promise.resolve().then(() => {
      if (cancelled) return;
      void loadHotels();
      void loadStaffs();
    });
    return () => {
      cancelled = true;
    };
  }, [isOpen, loadHotels, loadStaffs]);

  const loadCompanies = useCallback(async () => {
    if (companies.length > 0 || isLoadingCompanies) return;
    setIsLoadingCompanies(true);
    try {
      const res = await groupBookingService.getCompanies();
      setCompanies(res);
      if (res.length > 0 && !selectedCompanyId) {
        setSelectedCompanyId(res[0].id);
      }
    } catch (err: unknown) {
      console.warn('Lỗi khi tải danh sách doanh nghiệp B2B:', err);
    } finally {
      setIsLoadingCompanies(false);
    }
  }, [companies.length, isLoadingCompanies, selectedCompanyId]);

  // Load companies when modal opens
  useEffect(() => {
    if (!isOpen) return;
    let ignore = false;
    Promise.resolve().then(() => {
      if (!ignore) setIsLoadingCompanies(true);
    });
    groupBookingService
      .getCompanies()
      .then((res) => {
        if (!ignore) {
          setCompanies(res);
        }
      })
      .finally(() => {
        if (!ignore) {
          setIsLoadingCompanies(false);
        }
      });

    return () => {
      ignore = true;
    };
  }, [isOpen]);

  // Load hotel room types from API when hotelId changes or modal opens
  useEffect(() => {
    if (!isOpen || !effectiveHotelId) return;
    let ignore = false;
    Promise.resolve().then(() => {
      if (!ignore) setIsLoadingRoomTypes(true);
    });
    hotelRoomTypeService
      .filter({ hotelId: Number(effectiveHotelId), status: 'ACTIVE', page: 0, pageSize: 50 })
      .then((res) => {
        if (ignore) return;
        const content = res.result?.content || [];
        const items: RoomTypeItem[] = content.map((rt: HotelRoomTypeDto) => ({
          id: rt.id,
          name: rt.roomTypeName || rt.roomTypeCode || `Hạng phòng #${rt.id}`,
          basePrice: Number(rt.basePrice) || 1200000,
          totalQuantity: Number(rt.totalQuantity) || 0,
          taxCategoryId: rt.taxCategoryId,
        }));

        setAvailableRoomTypes(items);
        setRoomAvailabilityMap({});

        const inquiryRoomTypes =
          prefillInquiry && Number(effectiveHotelId) === Number(prefillInquiry.hotelId)
            ? prefillInquiry.requestedRoomTypes || prefillInquiry.roomTypes || []
            : [];

        if (inquiryRoomTypes.length > 0) {
          const dedupedBlocks = new Map<
            number,
            { hotelRoomTypeId: number; roomTypeName: string; blockedRooms: number; negotiatedRatePerNight: number }
          >();
          inquiryRoomTypes.forEach((rt) => {
            const matchedItem = items.find((it) => it.id === rt.hotelRoomTypeId);
            const existing = dedupedBlocks.get(rt.hotelRoomTypeId);
            if (existing) {
              existing.blockedRooms += rt.requestedRooms || 1;
            } else {
              dedupedBlocks.set(rt.hotelRoomTypeId, {
                hotelRoomTypeId: rt.hotelRoomTypeId,
                roomTypeName: matchedItem?.name || rt.roomTypeName || `Hạng phòng #${rt.hotelRoomTypeId}`,
                blockedRooms: rt.requestedRooms || 6,
                negotiatedRatePerNight: matchedItem?.basePrice || 1200000,
              });
            }
          });
          setBlocks(Array.from(dedupedBlocks.values()));
        } else {
          const defaultBlockedRooms =
            prefillInquiry && Number(effectiveHotelId) === Number(prefillInquiry.hotelId)
              ? Math.max(6, prefillInquiry.totalRooms || 6)
              : 6;
          if (items.length > 0) {
            setBlocks([
              {
                hotelRoomTypeId: items[0].id,
                roomTypeName: items[0].name,
                blockedRooms: defaultBlockedRooms,
                negotiatedRatePerNight: items[0].basePrice,
              },
            ]);
          } else {
            setBlocks([
              {
                hotelRoomTypeId: 1,
                roomTypeName: 'Standard Room',
                blockedRooms: defaultBlockedRooms,
                negotiatedRatePerNight: 1200000,
              },
            ]);
          }
        }
      })
      .catch((err: unknown) => {
        if (!ignore) {
          console.warn('Lỗi khi tải danh sách hạng phòng từ API:', err);
          setBlocks([
            {
              hotelRoomTypeId: 1,
              roomTypeName: 'Standard Room',
              blockedRooms: 6,
              negotiatedRatePerNight: 1200000,
            },
          ]);
        }
      })
      .finally(() => {
        if (!ignore) {
          setIsLoadingRoomTypes(false);
        }
      });

    return () => {
      ignore = true;
    };
  }, [isOpen, effectiveHotelId, prefillInquiry]);

  // Query live per-room-type availability for [checkInDate, checkOutDate)
  useEffect(() => {
    let ignore = false;
    if (!isOpen || availableRoomTypes.length === 0 || !checkInDate || !checkOutDate || checkOutDate <= checkInDate) {
      Promise.resolve().then(() => {
        if (!ignore) setRoomAvailabilityMap({});
      });
      return () => {
        ignore = true;
      };
    }

    const lastNight = addDaysIso(checkOutDate, -1);
    Promise.resolve().then(() => {
      if (!ignore) setIsLoadingAvailability(true);
    });

    Promise.all(
      availableRoomTypes.map(async (rt) => {
        try {
          const res = await apiClient.post<RoomAvailabilityItemDto[]>('/api/v1/inventory/availability/query', {
            hotelRoomTypeId: rt.id,
            startDate: checkInDate,
            endDate: lastNight,
          });
          const rows = res.result || [];
          if (rows.length === 0) return null;
          const minAvail = rows.reduce((minVal, item) => {
            const avail = Math.max(0, Number(item.availableCount ?? 0));
            return Math.min(minVal, avail);
          }, Number.MAX_SAFE_INTEGER);
          return {
            id: rt.id,
            minAvail: Math.min(rt.totalQuantity, minAvail),
          };
        } catch {
          return null;
        }
      })
    )
      .then((results) => {
        if (ignore) return;
        const nextMap: Record<number, number> = {};
        results.forEach((entry) => {
          if (entry) {
            nextMap[entry.id] = entry.minAvail;
          }
        });
        setRoomAvailabilityMap(nextMap);
      })
      .finally(() => {
        if (!ignore) {
          setIsLoadingAvailability(false);
        }
      });

    return () => {
      ignore = true;
    };
  }, [isOpen, availableRoomTypes, checkInDate, checkOutDate]);

  // Tính báo giá hợp đồng chuẩn xác từ Backend theo từng hạng phòng x từng đêm (hỗ trợ giao thoa VAT 2026 -> 2027)
  useEffect(() => {
    let ignore = false;
    if (!isOpen || !checkInDate || !checkOutDate || checkOutDate <= checkInDate || blocks.length === 0) {
      Promise.resolve().then(() => {
        if (!ignore) {
          setContractQuote(null);
          setIsLoadingQuote(false);
        }
      });
      return () => {
        ignore = true;
      };
    }

    const timer = setTimeout(async () => {
      if (ignore) return;
      setIsLoadingQuote(true);
      try {
        const res = await groupBookingService.quoteContract({
          hotelId: effectiveHotelId ? Number(effectiveHotelId) : undefined,
          checkInDate,
          checkOutDate,
          serviceFeeRate: 5.0,
          depositRate: 50.0,
          roomBlocks: blocks.map((b) => ({
            hotelRoomTypeId: b.hotelRoomTypeId,
            blockedRooms: Math.max(1, Number(b.blockedRooms) || 1),
            negotiatedRatePerNight: Math.max(0, Number(b.negotiatedRatePerNight) || 0),
          })),
        });
        if (!ignore && res.result) {
          setContractQuote(res.result);
          if (typeof res.result.vatRate === 'number' && res.result.vatRate >= 0) {
            setVatRate(res.result.vatRate);
          }
        }
      } catch {
        // Fallback: tra cứu thuế suất VAT từng đêm theo ngày lưu trú nếu quote endpoint tạm lỗi
        try {
          const d1Local = new Date(checkInDate);
          const d2Local = new Date(checkOutDate);
          const nightCount = Math.min(365, Math.max(1, Math.ceil((d2Local.getTime() - d1Local.getTime()) / 86400000)));
          const firstTaxCatId = availableRoomTypes.find((t) => t.id === blocks[0]?.hotelRoomTypeId)?.taxCategoryId;
          const nightlyRates = await Promise.all(
            Array.from({ length: nightCount }, (_, idx) => {
              const stayDate = addDaysIso(checkInDate, idx);
              return apiClient
                .get<number>('/api/v1/pricing/vat-rules/effective', {
                  params: firstTaxCatId ? { taxCategoryId: firstTaxCatId, date: stayDate } : { date: stayDate },
                })
                .then((r) => (typeof r.result === 'number' && r.result > 0 ? r.result : 10))
                .catch(() => 10);
            })
          );
          if (!ignore && nightlyRates.length > 0) {
            const avgRate = Number(
              (nightlyRates.reduce((s, v) => s + v, 0) / nightlyRates.length).toFixed(2)
            );
            setVatRate(avgRate);
            setContractQuote(null);
          }
        } catch {
          if (!ignore) setContractQuote(null);
        }
      } finally {
        if (!ignore) {
          setIsLoadingQuote(false);
        }
      }
    }, 180);

    return () => {
      ignore = true;
      clearTimeout(timer);
    };
  }, [isOpen, effectiveHotelId, checkInDate, checkOutDate, blocks, availableRoomTypes]);

  if (!isOpen) return null;

  const handleSelectExistingCompany = (id: number, forceOverwriteContact = false) => {
    setSelectedCompanyId(id);
    const comp = companies.find((c) => c.id === id);
    if (comp) {
      setNewCompanyName(comp.companyName);
      setNewCompanyTaxCode(comp.taxCode || '');
      setNewCompanyAddress(comp.address || '');
      if (forceOverwriteContact || !prefillInquiry) {
        setCompanyLegalRep(comp.contactPerson || '');
        setSignerName(comp.contactPerson || '');
        setNewContactPhone(comp.contactPhone || '');
        setNewContactEmail(comp.contactEmail || '');
      }
    }
  };

  const totalRooms = blocks.reduce((acc, b) => acc + (Number(b.blockedRooms) || 0), 0);
  const d1 = new Date(checkInDate);
  const d2 = new Date(checkOutDate);
  const nights = Math.max(1, Math.ceil((d2.getTime() - d1.getTime()) / (1000 * 60 * 60 * 24)));
  const todayMidnight = new Date();
  todayMidnight.setHours(0, 0, 0, 0);
  const daysUntilCheckIn = Math.ceil((d1.getTime() - todayMidnight.getTime()) / (1000 * 60 * 60 * 24));
  const isShortLeadWithin3Days = Number.isFinite(daysUntilCheckIn) && daysUntilCheckIn < 3;

  const localSubtotal = blocks.reduce(
    (acc, b) => acc + (Number(b.blockedRooms) || 0) * (Number(b.negotiatedRatePerNight) || 0) * nights,
    0
  );
  const localServiceFee = Math.round(localSubtotal * 0.05);
  const localVat = Math.round((localSubtotal + localServiceFee) * (vatRate / 100));
  const localTotalContractValue = localSubtotal + localServiceFee + localVat;
  const localDepositRequired = Math.round(localTotalContractValue * 0.5);

  const isQuoteSynced = Boolean(
    contractQuote &&
      contractQuote.nights === nights &&
      contractQuote.totalRooms === totalRooms &&
      Math.round(Number(contractQuote.subtotalAmount || 0)) === Math.round(localSubtotal)
  );

  const subtotal = isQuoteSynced ? Number(contractQuote!.subtotalAmount) : localSubtotal;
  const serviceFee = isQuoteSynced ? Number(contractQuote!.serviceFeeAmount) : localServiceFee;
  const effectiveVatRate = isQuoteSynced ? Number(contractQuote!.vatRate) : vatRate;
  const vat = isQuoteSynced ? Number(contractQuote!.vatAmount) : localVat;
  const totalContractValue = isQuoteSynced ? Number(contractQuote!.totalContractValue) : localTotalContractValue;
  const depositRequired = isQuoteSynced ? Number(contractQuote!.depositAmount) : localDepositRequired;

  const nightlyBreakdown: NightlyVatBreakdownItem[] = isQuoteSynced ? contractQuote!.nightlyBreakdown || [] : [];
  const distinctNightVatRates = Array.from(new Set(nightlyBreakdown.map((n) => Number(n.vatRate))));
  const hasMixedVatRates = distinctNightVatRates.length > 1;

  const getRoomTypeInfo = (hotelRoomTypeId: number) =>
    availableRoomTypes.find((t) => t.id === hotelRoomTypeId);

  const getMaxRoomsForType = (hotelRoomTypeId: number): number | undefined => {
    const rt = getRoomTypeInfo(hotelRoomTypeId);
    const avail = roomAvailabilityMap[hotelRoomTypeId];
    if (rt && avail !== undefined) {
      return Math.min(rt.totalQuantity, avail);
    }
    if (avail !== undefined) return avail;
    if (rt) return rt.totalQuantity;
    return undefined;
  };

  const hasUnusedRoomType = availableRoomTypes.some(
    (t) => !blocks.some((b) => b.hotelRoomTypeId === t.id)
  );

  const handleAddBlock = () => {
    const unusedList = availableRoomTypes.filter(
      (t) => !blocks.some((b) => b.hotelRoomTypeId === t.id)
    );
    if (unusedList.length === 0) {
      return;
    }
    const unused =
      unusedList.find((t) => (getMaxRoomsForType(t.id) ?? 0) > 0) || unusedList[0];
    const maxForUnused = getMaxRoomsForType(unused.id);
    const initialRooms =
      maxForUnused !== undefined && maxForUnused > 0 ? Math.min(2, maxForUnused) : 1;

    setBlocks((prev) => [
      ...prev,
      {
        hotelRoomTypeId: unused.id,
        roomTypeName: unused.name,
        blockedRooms: initialRooms,
        negotiatedRatePerNight: unused.basePrice,
      },
    ]);
    clearFieldError('roomBlocks');
    clearFieldError('totalRooms');
  };

  const handleRemoveBlock = (index: number) => {
    if (blocks.length <= 1) return;
    setBlocks((prev) => prev.filter((_, i) => i !== index));
    clearFieldError('roomBlocks');
    clearFieldError(`block_${index}`);
  };

  const handleBlockChange = (
    index: number,
    field: 'hotelRoomTypeId' | 'blockedRooms' | 'negotiatedRatePerNight',
    val: string | number
  ) => {
    if (field === 'hotelRoomTypeId') {
      const nextRoomTypeId = Number(val);
      const isDuplicate = blocks.some(
        (other, otherIdx) => otherIdx !== index && other.hotelRoomTypeId === nextRoomTypeId
      );
      if (isDuplicate) {
        return;
      }
    }

    setBlocks((prev) => {
      const copy = [...prev];
      if (field === 'hotelRoomTypeId') {
        const selected = availableRoomTypes.find((t) => t.id === Number(val));
        if (selected) {
          copy[index] = {
            ...copy[index],
            hotelRoomTypeId: selected.id,
            roomTypeName: selected.name,
            negotiatedRatePerNight: selected.basePrice,
          };
        }
      } else if (field === 'blockedRooms') {
        copy[index] = {
          ...copy[index],
          blockedRooms: Math.max(1, Math.floor(Number(val) || 1)),
        };
      } else if (field === 'negotiatedRatePerNight') {
        copy[index] = {
          ...copy[index],
          negotiatedRatePerNight: Math.max(0, Number(val) || 0),
        };
      }
      return copy;
    });
    clearFieldError('roomBlocks');
    clearFieldError(`block_${index}`);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    const compName = newCompanyName.trim();
    const compTax = newCompanyTaxCode.trim();
    const gName = groupName.trim();

    const errors: Record<string, string> = {};

    if (!compName) {
      errors.newCompanyName = 'Vui lòng nhập tên công ty / doanh nghiệp hoặc đoàn thể';
    }
    if (!compTax) {
      errors.newCompanyTaxCode = 'Vui lòng nhập mã số thuế doanh nghiệp (hoặc MST/định danh đoàn)';
    } else if (compTax.length < 8) {
      errors.newCompanyTaxCode = 'Mã số thuế quá ngắn (tối thiểu 8 ký tự)';
    }
    if (!selectedStaffId) {
      errors.selectedStaffId = 'Vui lòng chọn nhân viên phụ trách hợp đồng (bắt buộc)';
    }
    if (!gName) {
      errors.groupName = 'Vui lòng nhập tên đoàn hoặc mục đích sự kiện';
    }
    if (!checkInDate) {
      errors.checkInDate = 'Vui lòng chọn ngày nhận phòng';
    }
    if (!checkOutDate) {
      errors.checkOutDate = 'Vui lòng chọn ngày trả phòng';
    } else if (checkInDate && checkOutDate <= checkInDate) {
      errors.checkOutDate = 'Ngày trả phòng phải sau ngày nhận phòng ít nhất 1 đêm';
    }
    if (totalGuests < 1) {
      errors.totalGuests = 'Số lượng khách phải tối thiểu 1 người';
    }
    if (totalRooms < 6) {
      errors.totalRooms = `Quy định khách đoàn (GIT) yêu cầu tối thiểu 6 phòng (hiện tại: ${totalRooms} phòng)`;
    }

    const seenRoomTypeIds = new Set<number>();
    blocks.forEach((b, idx) => {
      if (seenRoomTypeIds.has(b.hotelRoomTypeId)) {
        const msg = `Hạng phòng "${b.roomTypeName}" đang bị chọn trùng. Vui lòng giữ 1 dòng cho mỗi hạng phòng.`;
        errors[`block_${idx}`] = msg;
        if (!errors.roomBlocks) errors.roomBlocks = msg;
        return;
      }
      seenRoomTypeIds.add(b.hotelRoomTypeId);

      const rt = getRoomTypeInfo(b.hotelRoomTypeId);
      const physCap = rt?.totalQuantity;
      const availCap = roomAvailabilityMap[b.hotelRoomTypeId];
      const requested = Number(b.blockedRooms) || 0;

      if (physCap !== undefined && requested > physCap) {
        const msg = `Hạng phòng "${b.roomTypeName}" chỉ có tối đa ${physCap} phòng vật lý (đang chọn ${requested} phòng).`;
        errors[`block_${idx}`] = msg;
        if (!errors.roomBlocks) errors.roomBlocks = msg;
      } else if (availCap !== undefined && requested > availCap) {
        const msg = `Hạng phòng "${b.roomTypeName}" chỉ còn tối đa ${availCap} phòng khả dụng trong khoảng ${checkInDate} → ${checkOutDate} (đang chọn ${requested} phòng).`;
        errors[`block_${idx}`] = msg;
        if (!errors.roomBlocks) errors.roomBlocks = msg;
      }
    });
    if (newContactEmail.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(newContactEmail.trim())) {
      errors.newContactEmail = 'Định dạng email liên hệ không hợp lệ';
    }
    if (newContactPhone.trim() && !/^[0-9+()\-.\s]{9,15}$/.test(newContactPhone.trim())) {
      errors.newContactPhone = 'Số điện thoại không hợp lệ (từ 9 đến 15 số)';
    }

    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      const firstError = Object.values(errors)[0];
      setError(firstError);

      setTimeout(() => {
        const errorEl = document.querySelector('.has-field-error');
        if (errorEl) {
          errorEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }
      }, 50);
      return;
    }

    try {
      setIsSubmitting(true);
      let effectiveCompanyId = selectedCompanyId;

      // CÁCH 2: Nếu người dùng nhập thông tin công ty mới (chưa có ID hoặc ở tab Nhập mới)
      // Tự động gọi API POST /api/v1/companies để lưu vào DB và lấy ID thật
      if (!effectiveCompanyId) {
        try {
          const createCompanyRes = await groupBookingService.createCompany({
            name: compName,
            taxCode: compTax,
            address: newCompanyAddress.trim() || undefined,
            contactName: signerName.trim() || companyLegalRep.trim() || undefined,
            contactPhone: newContactPhone.trim() || undefined,
            contactEmail: newContactEmail.trim() || undefined,
          });

          if (createCompanyRes.result?.id) {
            effectiveCompanyId = Number(createCompanyRes.result.id);
          }
        } catch (companyErr: unknown) {
          console.warn('Lỗi khi tạo công ty mới, đối chiếu theo MST trong danh bạ:', companyErr);
          const refreshed = await groupBookingService.getCompanies().catch(() => companies);
          const matchedByTax = refreshed.find(
            (c) => c.taxCode && c.taxCode.trim().toLowerCase() === compTax.toLowerCase()
          );
          if (matchedByTax) {
            effectiveCompanyId = matchedByTax.id;
          } else {
            const errMsg =
              (companyErr as { response?: { data?: { message?: string } } })?.response?.data?.message ||
              `Không thể tạo hoặc tìm thấy doanh nghiệp với MST "${compTax}". Vui lòng chọn từ danh bạ hoặc kiểm tra lại MST.`;
            throw new Error(errMsg, { cause: companyErr });
          }
        }
      }

      if (!effectiveCompanyId) {
        throw new Error('Không thể khởi tạo mã doanh nghiệp trong hệ thống. Vui lòng thử lại.');
      }

      const payload: GroupContractCreateRequest = {
        inquiryId: prefillInquiry?.id,
        hotelId: Number(effectiveHotelId),
        companyId: Number(effectiveCompanyId),
        groupName: groupName.trim(),
        companyTaxCode: compTax,
        companyLegalRepresentative: companyLegalRep.trim() || undefined,
        signerName: signerName.trim() || undefined,
        signerTitle: signerTitle.trim() || undefined,
        checkInDate,
        checkOutDate,
        totalRooms,
        totalGuests: Math.max(1, Number(totalGuests) || totalRooms * 2),
        serviceFeeRate: 5.0,
        vatRate: effectiveVatRate,
        depositRate: 50.0,
        specialRequests: specialRequests.trim() || undefined,
        governingLaw: 'VIETNAMESE_LAW',
        roomBlocks: blocks.map((b) => ({
          hotelRoomTypeId: b.hotelRoomTypeId,
          blockedRooms: b.blockedRooms,
          negotiatedRatePerNight: b.negotiatedRatePerNight,
        })),
      };

      await onSubmit(payload, Number(selectedStaffId));
      resetForm();
      onClose();
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Có lỗi xảy ra khi tạo hợp đồng đoàn';
      setError(msg);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-xs p-3 sm:p-4 overflow-y-auto scrollbar-none">
      <div className="relative w-full max-w-4xl max-h-[92vh] flex flex-col bg-white rounded-2xl shadow-2xl border border-neutral-200 overflow-hidden my-auto animate-in fade-in zoom-in-95 duration-200">
        {/* Header - Cố định ở đầu modal */}
        <div className="bg-neutral-900 text-white px-6 py-4 flex items-center justify-between border-b border-neutral-800 shrink-0">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-red-600 text-white flex items-center justify-center font-bold shadow-xs">
              <Users className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-lg font-black tracking-tight text-white uppercase">
                Tạo Hợp Đồng Khách Đoàn
              </h2>
              <p className="text-xs text-neutral-400">
                Lập hợp đồng B2B, khởi tạo Room Block và thiết lập cọc tối thiểu 50%
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={handleClose}
            aria-label="Đóng"
            className="p-2 text-neutral-400 hover:text-white rounded-lg hover:bg-neutral-800 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Form Container */}
        <form onSubmit={handleSubmit} className="flex flex-col flex-1 overflow-hidden">
          {/* Body có thể cuộn xuống thoải mái và ẩn thanh cuộn */}
          <div className="flex-1 overflow-y-auto scrollbar-none p-6 space-y-6 overscroll-contain">
            {error && (
              <div className="p-3.5 bg-red-50 border border-red-200 rounded-xl flex items-center gap-3 text-red-700 text-xs font-semibold animate-in fade-in">
                <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
                <span>{error}</span>
              </div>
            )}

          {prefillInquiry && (
            <div className="bg-red-50/70 border border-red-200 rounded-2xl p-3.5 text-xs space-y-1 text-neutral-700">
              <div className="font-bold text-red-700 flex flex-wrap items-center justify-between gap-2">
                <span>Đang lập hợp đồng từ Yêu cầu #{prefillInquiry.inquiryNumber}</span>
                <span>
                  {prefillInquiry.totalRooms} phòng • {prefillInquiry.totalGuests} khách
                  {prefillInquiry.adultsCount != null
                    ? ` (${prefillInquiry.adultsCount} NL${prefillInquiry.childrenCount ? `, ${prefillInquiry.childrenCount} TE` : ''}${prefillInquiry.infantsCount ? `, ${prefillInquiry.infantsCount} EB` : ''})`
                    : ''}
                </span>
              </div>
              <div className="flex flex-wrap gap-x-4 gap-y-0.5 text-[11px] text-neutral-600">
                <span>
                  <strong>Khách sạn:</strong> {prefillInquiry.hotelName || `#${prefillInquiry.hotelId}`}
                </span>
                <span>
                  <strong>Ngân sách dự kiến:</strong>{' '}
                  {prefillInquiry.estimatedBudget
                    ? `${Number(prefillInquiry.estimatedBudget).toLocaleString('vi-VN')} đ`
                    : 'Chưa khai báo'}
                </span>
                {prefillInquiry.specialRequests && (
                  <span>
                    <strong>Yêu cầu bổ sung:</strong> {prefillInquiry.specialRequests}
                  </span>
                )}
              </div>
            </div>
          )}

          {/* Section 1: Doanh nghiệp B2B (Hỗ trợ Cách 2: Nhập trực tiếp linh hoạt) */}
          <div className="space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-neutral-200 pb-2">
              <h3 className="text-xs font-black uppercase text-neutral-900 tracking-wider flex items-center gap-2">
                <Building2 className="w-4 h-4 text-red-600" />
                1. Thông Tin Doanh Nghiệp Đối Tác & Đoàn Khách
              </h3>

              {/* Mode Toggle Buttons: Nhập mới (Cách 2) vs Chọn từ danh bạ */}
              <div className="inline-flex p-1 bg-neutral-100 rounded-xl text-xs font-bold">
                <button
                  type="button"
                  onClick={() => setCompanyMode('NEW')}
                  className={`px-3 py-1 rounded-lg transition-all cursor-pointer flex items-center gap-1.5 ${companyMode === 'NEW'
                    ? 'bg-white text-neutral-900 shadow-2xs font-black'
                    : 'text-neutral-500 hover:text-neutral-800'
                    }`}
                >
                  <PenTool className="w-3.5 h-3.5 text-red-600" />
                  <span>Nhập thông tin mới</span>
                </button>
                <button
                  type="button"
                  onClick={() => setCompanyMode('EXISTING')}
                  className={`px-3 py-1 rounded-lg transition-all cursor-pointer flex items-center gap-1.5 ${companyMode === 'EXISTING'
                    ? 'bg-white text-neutral-900 shadow-2xs font-black'
                    : 'text-neutral-500 hover:text-neutral-800'
                    }`}
                >
                  <Search className="w-3.5 h-3.5 text-neutral-600" />
                  <span>Chọn từ danh bạ ({companies.length})</span>
                </button>
              </div>
            </div>

            {/* Nếu ở chế độ chọn từ danh bạ */}
            {companyMode === 'EXISTING' && (
              <div className="p-3 bg-neutral-50 border border-neutral-200 rounded-xl space-y-2">
                <div className="flex items-center justify-between gap-2">
                  <label className="text-xs font-bold text-neutral-700 uppercase flex items-center gap-2">
                    <span>Chọn Doanh Nghiệp B2B Có Sẵn</span>
                    {isLoadingCompanies && (
                      <span className="text-[11px] text-neutral-500 font-normal flex items-center gap-1">
                        <Loader2 className="w-3 h-3 animate-spin text-red-600" />
                        Đang tải từ API...
                      </span>
                    )}
                  </label>
                  {selectedCompanyId > 0 && (
                    <button
                      type="button"
                      onClick={() => handleSelectExistingCompany(selectedCompanyId, true)}
                      className="text-[11px] font-bold text-red-600 hover:text-red-700 hover:underline cursor-pointer"
                    >
                      Dùng liên hệ mặc định của công ty
                    </button>
                  )}
                </div>
                <Select<number>
                  value={selectedCompanyId}
                  onChange={(val) => handleSelectExistingCompany(val)}
                  onOpen={loadCompanies}
                  isLoading={isLoadingCompanies}
                  options={companies.map((c) => ({
                    value: c.id,
                    label: c.companyName,
                    badge: c.taxCode ? `MST: ${c.taxCode}` : undefined,
                    description: c.address,
                  }))}
                  placeholder="Chọn doanh nghiệp..."
                  size="sm"
                />
                <p className="text-[11px] text-neutral-500">
                  * Tên công ty &amp; MST được lấy theo danh bạ; bạn vẫn có thể sửa tạm thời Người đại diện / SĐT / Email bên dưới cho riêng hợp đồng này.
                </p>
              </div>
            )}

            {/* Các trường nhập liệu doanh nghiệp trực tiếp (Cách 2) */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div ref={companyComboboxRef} className={cn('relative', fieldErrors.newCompanyName ? 'has-field-error' : '')}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1 flex items-center justify-between gap-2">
                  <span>Tên Doanh Nghiệp / Cơ Quan Đối Tác *</span>
                  {selectedCompanyId > 0 && (
                    <span className="text-[10px] font-semibold normal-case text-emerald-700 bg-emerald-50 border border-emerald-200 px-2 py-0.5 rounded-full">
                      Đã liên kết danh bạ (#{selectedCompanyId})
                    </span>
                  )}
                </label>
                <div className="relative">
                  <input
                    type="text"
                    value={newCompanyName}
                    onFocus={() => setIsCompanyComboboxOpen(true)}
                    onChange={(e) => {
                      const val = e.target.value;
                      setNewCompanyName(val);
                      setSelectedCompanyId(0);
                      setIsCompanyComboboxOpen(true);
                      clearFieldError('newCompanyName');
                    }}
                    placeholder="Nhập mới hoặc chọn từ danh bạ..."
                    className={cn(
                      'w-full h-11 pl-3.5 pr-9 border rounded-xl text-sm font-semibold focus:outline-none transition-all',
                      fieldErrors.newCompanyName
                        ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                        : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                    )}
                  />
                  <button
                    type="button"
                    aria-label="Chọn doanh nghiệp từ danh bạ"
                    onClick={() => setIsCompanyComboboxOpen((prev) => !prev)}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-neutral-400 hover:text-neutral-700 cursor-pointer"
                  >
                    <ChevronDown className={`w-4 h-4 transition-transform ${isCompanyComboboxOpen ? 'rotate-180' : ''}`} />
                  </button>
                </div>

                {isCompanyComboboxOpen && companies.length > 0 && (
                  <div className="absolute z-50 mt-1.5 w-full max-h-56 overflow-y-auto bg-white border border-neutral-200 rounded-xl shadow-xl py-1">
                    {companies
                      .filter((c) => {
                        const q = newCompanyName.trim().toLowerCase();
                        if (!q || selectedCompanyId === c.id) return true;
                        return (
                          c.companyName.toLowerCase().includes(q) ||
                          (c.taxCode && c.taxCode.toLowerCase().includes(q))
                        );
                      })
                      .map((c) => (
                        <button
                          key={c.id}
                          type="button"
                          onClick={() => {
                            handleSelectExistingCompany(c.id);
                            setIsCompanyComboboxOpen(false);
                            clearFieldError('newCompanyName');
                            clearFieldError('newCompanyTaxCode');
                          }}
                          className={cn(
                            'w-full text-left px-3.5 py-2 text-xs hover:bg-red-50 transition-colors cursor-pointer flex items-center justify-between gap-2',
                            selectedCompanyId === c.id ? 'bg-red-50/70 text-red-700 font-bold' : 'text-neutral-800'
                          )}
                        >
                          <div className="min-w-0">
                            <div className="font-bold truncate">{c.companyName}</div>
                            {c.contactPerson && (
                              <div className="text-[11px] text-neutral-500 truncate">
                                Liên hệ mặc định: {c.contactPerson}
                              </div>
                            )}
                          </div>
                          {c.taxCode && (
                            <span className="shrink-0 px-2 py-0.5 bg-neutral-100 text-neutral-600 font-mono text-[10px] rounded-md">
                              MST: {c.taxCode}
                            </span>
                          )}
                        </button>
                      ))}
                  </div>
                )}

                {fieldErrors.newCompanyName && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.newCompanyName}
                  </p>
                )}
              </div>

              <div className={fieldErrors.newCompanyTaxCode ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Mã Số Thuế Doanh Nghiệp *
                </label>
                <input
                  type="text"
                  value={newCompanyTaxCode}
                  onChange={(e) => {
                    setNewCompanyTaxCode(e.target.value);
                    clearFieldError('newCompanyTaxCode');
                  }}
                  placeholder="0100109106"
                  className={cn(
                    'w-full h-11 px-3.5 border rounded-xl text-sm font-semibold focus:outline-none font-mono transition-all',
                    fieldErrors.newCompanyTaxCode
                      ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                      : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                  )}
                />
                {fieldErrors.newCompanyTaxCode && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.newCompanyTaxCode}
                  </p>
                )}
              </div>

              <div className={fieldErrors.groupName ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Tên đoàn / Mục đích sự kiện *
                </label>
                <input
                  type="text"
                  value={groupName}
                  onChange={(e) => {
                    setGroupName(e.target.value);
                    clearFieldError('groupName');
                  }}
                  placeholder="VD: Đoàn Hội Thảo Tổng Kết Q4/2026"
                  className={cn(
                    'w-full h-11 px-3.5 border rounded-xl text-sm font-semibold focus:outline-none transition-all',
                    fieldErrors.groupName
                      ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                      : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                  )}
                />
                {fieldErrors.groupName && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.groupName}
                  </p>
                )}
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Địa chỉ trụ sở đối tác
                </label>
                <input
                  type="text"
                  value={newCompanyAddress}
                  onChange={(e) => setNewCompanyAddress(e.target.value)}
                  placeholder="VD: 765 Nguyễn Văn Linh, Long Biên, Hà Nội"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm font-medium focus:ring-2 focus:ring-red-500 focus:outline-none"
                />
              </div>

              <div className={fieldErrors.newContactPhone ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Số điện thoại liên hệ
                </label>
                <input
                  type="text"
                  value={newContactPhone}
                  onChange={(e) => {
                    setNewContactPhone(e.target.value);
                    clearFieldError('newContactPhone');
                  }}
                  placeholder="VD: 0912345678"
                  className={cn(
                    'w-full h-11 px-3.5 border rounded-xl text-sm font-medium focus:outline-none transition-all',
                    fieldErrors.newContactPhone
                      ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                      : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                  )}
                />
                {fieldErrors.newContactPhone && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.newContactPhone}
                  </p>
                )}
              </div>

              <div className={fieldErrors.newContactEmail ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Email liên hệ đối tác
                </label>
                <input
                  type="email"
                  value={newContactEmail}
                  onChange={(e) => {
                    setNewContactEmail(e.target.value);
                    clearFieldError('newContactEmail');
                  }}
                  placeholder="contact@company.com"
                  className={cn(
                    'w-full h-11 px-3.5 border rounded-xl text-sm font-medium focus:outline-none transition-all',
                    fieldErrors.newContactEmail
                      ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                      : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                  )}
                />
                {fieldErrors.newContactEmail && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.newContactEmail}
                  </p>
                )}
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Người đại diện pháp luật
                </label>
                <input
                  type="text"
                  value={companyLegalRep}
                  onChange={(e) => setCompanyLegalRep(e.target.value)}
                  placeholder="VD: Thân Đức Việt"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm font-medium focus:ring-2 focus:ring-red-500 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Chức danh
                </label>
                <input
                  type="text"
                  value={signerTitle}
                  onChange={(e) => setSignerTitle(e.target.value)}
                  placeholder="Giám đốc điều hành"
                  className="w-full h-11 px-3.5 border border-neutral-300 rounded-xl text-sm font-medium focus:ring-2 focus:ring-red-500 focus:outline-none"
                />
              </div>
            </div>
          </div>

          {/* Section 2: Khách sạn & Lịch lưu trú */}
          <div className="space-y-4">
            <h3 className="text-xs font-black uppercase text-neutral-900 tracking-wider flex items-center gap-2 border-b border-neutral-200 pb-2">
              <Calendar className="w-4 h-4 text-red-600" />
              2. Khách Sạn & Lịch Trình Lưu Trú
            </h3>

            {/* Hàng 1: Khách sạn cơ sở & Nhân viên phụ trách */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1 flex items-center justify-between">
                  <span>Khách sạn tiếp nhận *</span>
                  {isLoadingHotels && (
                    <span className="text-[11px] text-neutral-500 font-normal flex items-center gap-1">
                      <Loader2 className="w-3 h-3 animate-spin text-red-600" />
                      Đang tải...
                    </span>
                  )}
                </label>
                <Select<number>
                  value={effectiveHotelId}
                  onChange={(val) => setHotelId(val)}
                  onOpen={loadHotels}
                  isLoading={isLoadingHotels}
                  loadingText="Đang tải danh sách cơ sở..."
                  placeholder="Chọn khách sạn tiếp nhận..."
                  options={displayHotels.map((h) => ({
                    value: h.id,
                    label: h.name,
                  }))}
                  prefixIcon={<Building2 className="w-4 h-4 text-neutral-400" />}
                />
              </div>

              <div className={fieldErrors.selectedStaffId ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1 flex items-center justify-between">
                  <span className="flex items-center gap-1">
                    <span>Nhân viên phụ trách *</span>
                  </span>
                </label>
                <div className={cn(fieldErrors.selectedStaffId && 'ring-2 ring-red-500/40 rounded-xl')}>
                  <Select<number>
                    value={selectedStaffId === '' ? 0 : selectedStaffId}
                    onChange={(val) => {
                      setSelectedStaffId(val);
                      clearFieldError('selectedStaffId');
                    }}
                    onOpen={loadStaffs}
                    isLoading={isLoadingStaffs}
                    placeholder="Chọn nhân viên phụ trách..."
                    options={staffs.map((s) => ({
                      value: s.id,
                      label: `${s.fullName || s.username} (#${s.id})`,
                      badge: s.roleName || s.departmentName || undefined,
                      description: s.email ? `${s.email}${s.phone ? ` • ${s.phone}` : ''}` : s.phone,
                    }))}
                  />
                </div>
                {fieldErrors.selectedStaffId && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.selectedStaffId}
                  </p>
                )}
              </div>
            </div>

            {/* Hàng 2: Lịch trình & Số lượng khách */}
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <div className={fieldErrors.checkInDate ? 'has-field-error' : ''}>
                <DateInput
                  label="Ngày nhận phòng *"
                  required
                  value={checkInDate}
                  onChange={(val) => {
                    setCheckInDate(val);
                    clearFieldError('checkInDate');
                  }}
                  error={fieldErrors.checkInDate}
                />
              </div>

              <div className={fieldErrors.checkOutDate ? 'has-field-error' : ''}>
                <DateInput
                  label="Ngày trả phòng *"
                  required
                  min={checkInDate}
                  value={checkOutDate}
                  onChange={(val) => {
                    setCheckOutDate(val);
                    clearFieldError('checkOutDate');
                  }}
                  error={fieldErrors.checkOutDate}
                />
              </div>

              <div className={fieldErrors.totalGuests ? 'has-field-error' : ''}>
                <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                  Dự kiến số khách *
                </label>
                <input
                  type="number"
                  min="1"
                  value={totalGuests}
                  onChange={(e) => {
                    setTotalGuests(Number(e.target.value));
                    clearFieldError('totalGuests');
                  }}
                  className={cn(
                    'w-full h-11 px-3 border rounded-xl text-sm font-semibold text-center focus:outline-none transition-all',
                    fieldErrors.totalGuests
                      ? 'border-red-500 bg-red-50/20 focus:ring-2 focus:ring-red-500/20'
                      : 'border-neutral-300 focus:ring-2 focus:ring-red-500'
                  )}
                />
                {fieldErrors.totalGuests && (
                  <p className="text-xs text-red-600 font-medium mt-1 flex items-center gap-1">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                    {fieldErrors.totalGuests}
                  </p>
                )}
              </div>
            </div>
          </div>

          {/* Section 3: Cấu hình Room Block */}
          <div className="space-y-4">
            <div className="flex items-center justify-between border-b border-neutral-200 pb-2">
              <div className="flex items-center gap-2">
                <BedDouble className="w-4 h-4 text-red-600" />
                <h3 className="text-xs font-black uppercase text-neutral-900 tracking-wider">
                  3. Thiết Lập Khối Phòng Đoàn (Room Block)
                </h3>
                {(isLoadingRoomTypes || isLoadingAvailability) && (
                  <span className="text-[11px] text-neutral-500 flex items-center gap-1 font-normal">
                    <Loader2 className="w-3 h-3 animate-spin text-red-600" />
                    {isLoadingRoomTypes ? 'Đang tải hạng phòng...' : 'Đang kiểm tra tồn phòng khả dụng...'}
                  </span>
                )}
              </div>
              <button
                type="button"
                onClick={handleAddBlock}
                disabled={!hasUnusedRoomType || availableRoomTypes.length === 0}
                title={
                  hasUnusedRoomType
                    ? 'Thêm hạng phòng mới cho hợp đồng'
                    : 'Đã chọn hết tất cả hạng phòng của khách sạn'
                }
                className="inline-flex items-center gap-1 px-3 py-1.5 bg-neutral-100 hover:bg-neutral-200 text-neutral-700 rounded-lg text-xs font-bold transition-colors cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed disabled:hover:bg-neutral-100"
              >
                <Plus className="w-3.5 h-3.5 text-neutral-600" />
                {hasUnusedRoomType ? 'Thêm loại phòng' : 'Đã hết loại phòng'}
              </button>
            </div>

            {(fieldErrors.totalRooms || fieldErrors.roomBlocks) && (
              <div className="has-field-error p-3.5 bg-red-50 border border-red-200 rounded-xl flex items-center gap-2 text-red-700 text-xs font-semibold animate-in fade-in">
                <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
                <span>{fieldErrors.totalRooms || fieldErrors.roomBlocks}</span>
              </div>
            )}

            <div className="space-y-3">
              {blocks.map((block, idx) => {
                const rtInfo = getRoomTypeInfo(block.hotelRoomTypeId);
                const physCap = rtInfo?.totalQuantity;
                const availCap = roomAvailabilityMap[block.hotelRoomTypeId];
                const maxAllowed = getMaxRoomsForType(block.hotelRoomTypeId);
                const rowError = fieldErrors[`block_${idx}`];
                const isOverCap = maxAllowed !== undefined && block.blockedRooms > maxAllowed;

                return (
                  <div
                    key={idx}
                    className={cn(
                      'p-3.5 rounded-xl border transition-colors space-y-2',
                      rowError || isOverCap
                        ? 'has-field-error bg-red-50/40 border-red-300'
                        : 'bg-neutral-50 border-neutral-200'
                    )}
                  >
                    <div className="grid grid-cols-1 md:grid-cols-12 gap-3 items-center">
                      <div className="md:col-span-6">
                        <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                          Loại phòng
                        </label>
                        <Select<number>
                          value={block.hotelRoomTypeId}
                          onChange={(val) => handleBlockChange(idx, 'hotelRoomTypeId', val)}
                          options={availableRoomTypes.map((t) => {
                            const isUsedElsewhere = blocks.some(
                              (other, otherIdx) => otherIdx !== idx && other.hotelRoomTypeId === t.id
                            );
                            const optAvail = roomAvailabilityMap[t.id];
                            const optMax =
                              optAvail !== undefined ? Math.min(t.totalQuantity, optAvail) : t.totalQuantity;
                            const isExhausted = optMax <= 0 && t.id !== block.hotelRoomTypeId;
                            return {
                              value: t.id,
                              label: t.name,
                              badge: `${t.basePrice.toLocaleString('vi-VN')} đ/đêm`,
                              disabled: isUsedElsewhere || isExhausted,
                              description: isUsedElsewhere
                                ? `Đã chọn ở dòng khác • Khả dụng: ${optMax}/${t.totalQuantity} phòng`
                                : `Khả dụng: ${optMax}/${t.totalQuantity} phòng (${nights} đêm)`,
                            };
                          })}
                          size="sm"
                        />
                      </div>

                      <div className="md:col-span-2">
                        <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                          Số phòng
                        </label>
                        <input
                          type="number"
                          min="1"
                          max={maxAllowed !== undefined && maxAllowed > 0 ? maxAllowed : undefined}
                          value={block.blockedRooms}
                          onChange={(e) => {
                            handleBlockChange(idx, 'blockedRooms', e.target.value);
                            clearFieldError('totalRooms');
                          }}
                          className={cn(
                            'w-full h-10 px-3 bg-white border rounded-lg text-xs font-bold text-center focus:ring-2 focus:outline-none',
                            rowError || isOverCap
                              ? 'border-red-500 text-red-700 focus:ring-red-500/20'
                              : 'border-neutral-300 focus:ring-red-500'
                          )}
                        />
                      </div>

                      <div className="md:col-span-3">
                        <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                          Đơn giá thỏa thuận (đ/đêm)
                        </label>
                        <input
                          type="number"
                          min="0"
                          step="50000"
                          value={block.negotiatedRatePerNight}
                          onChange={(e) => handleBlockChange(idx, 'negotiatedRatePerNight', e.target.value)}
                          className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-lg text-xs font-bold text-right focus:ring-2 focus:ring-red-500 focus:outline-none"
                        />
                      </div>

                      <div className="md:col-span-1 flex justify-center pt-5 md:pt-4">
                        {blocks.length > 1 && (
                          <button
                            type="button"
                            onClick={() => handleRemoveBlock(idx)}
                            className="p-2 text-neutral-400 hover:text-red-600 rounded-lg hover:bg-red-50 transition-colors cursor-pointer"
                            title="Xóa loại phòng"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center justify-between gap-2 text-[11px]">
                      {physCap !== undefined && (
                        <span className={cn('font-medium', isOverCap ? 'text-red-600 font-bold' : 'text-neutral-500')}>
                          Tổng phòng vật lý: <strong>{physCap}</strong>
                          {availCap !== undefined && (
                            <>
                              {' '}• Khả dụng ({checkInDate} → {checkOutDate}):{' '}
                              <strong className={availCap < block.blockedRooms ? 'text-red-600' : 'text-emerald-700'}>
                                {availCap} phòng
                              </strong>
                            </>
                          )}
                        </span>
                      )}
                      {(rowError || isOverCap) && (
                        <span className="text-red-600 font-semibold flex items-center gap-1">
                          <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                          {rowError ||
                            (availCap !== undefined && block.blockedRooms > availCap
                              ? `Vượt quá số phòng khả dụng (tối đa ${availCap} phòng)`
                              : `Vượt quá tổng số phòng vật lý (tối đa ${physCap} phòng)`)}
                        </span>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          {/* Section 4: Ghi chú & Tóm tắt tài chính */}
          <div className="space-y-4">
            <div>
              <label className="block text-xs font-bold text-neutral-700 uppercase mb-1">
                Yêu cầu đặc biệt / Hội trường / Tiệc
              </label>
              <textarea
                rows={2}
                value={specialRequests}
                onChange={(e) => setSpecialRequests(e.target.value)}
                placeholder="VD: Hội trường 80 người set up chữ U ngày 16/11, xuất hóa đơn VAT công ty..."
                className="w-full p-3 border border-neutral-300 rounded-xl text-xs font-medium focus:ring-2 focus:ring-red-500 focus:outline-none"
              />
            </div>

            {/* Financial Summary Card */}
            <div className="bg-neutral-900 text-white rounded-xl p-4 space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="text-neutral-400">Tổng số phòng block:</span>
                <span
                  className={`font-black text-sm ${totalRooms >= 6 ? 'text-green-400' : 'text-red-400'
                    }`}
                >
                  {totalRooms} phòng {totalRooms < 6 && '(Yêu cầu tối thiểu 6 phòng)'}
                </span>
              </div>
              <div className="flex items-center justify-between text-xs">
                <span className="text-neutral-400">Tiền phòng trước thuế phí ({nights} đêm):</span>
                <span className="font-semibold text-neutral-200">
                  {subtotal.toLocaleString('vi-VN')} đ
                </span>
              </div>
              <div className="flex items-center justify-between text-xs">
                <span className="text-neutral-400">Phí phục vụ (5%):</span>
                <span className="text-neutral-300">{serviceFee.toLocaleString('vi-VN')} đ</span>
              </div>
              <div className="flex items-center justify-between text-xs">
                <span className="text-neutral-400 flex items-center gap-1.5">
                  {hasMixedVatRates
                    ? `Thuế GTGT / VAT (${distinctNightVatRates.join('% → ')}%, TB ${effectiveVatRate}%):`
                    : `Thuế GTGT / VAT (${effectiveVatRate}%):`}
                  {isLoadingQuote && <Loader2 className="w-3 h-3 animate-spin text-neutral-400" />}
                </span>
                <span className="text-neutral-300">{vat.toLocaleString('vi-VN')} đ</span>
              </div>
              {hasMixedVatRates && nightlyBreakdown.length > 0 && (
                <div className="pl-3 border-l-2 border-neutral-700 space-y-1 text-[11px] text-neutral-400">
                  {nightlyBreakdown.map((item) => (
                    <div key={item.stayDate} className="flex items-center justify-between">
                      <span>
                        • Đêm {item.stayDate} (VAT {Number(item.vatRate)}%):
                      </span>
                      <span>{Number(item.vatAmount).toLocaleString('vi-VN')} đ</span>
                    </div>
                  ))}
                </div>
              )}
              <div className="border-t border-neutral-800 pt-2 flex items-center justify-between text-xs">
                <span className="text-neutral-200 font-bold">Tổng giá trị hợp đồng (Total):</span>
                <span className="font-black text-white text-sm">
                  {totalContractValue.toLocaleString('vi-VN')} đ
                </span>
              </div>
              <div className="border-t border-neutral-800 pt-2 flex items-center justify-between text-sm">
                <span className="text-red-400 font-bold flex items-center gap-1.5">
                  <DollarSign className="w-4 h-4 text-red-500" />
                  Tiền cọc tối thiểu 50% (Điều 328 BLDS):
                </span>
                <span className="font-black text-red-400 text-base">
                  {depositRequired.toLocaleString('vi-VN')} đ
                </span>
              </div>
            </div>
          </div>
        </div>

        {/* Footer - Cố định ở đáy modal, luôn nhìn thấy nút và tổng tiền */}
        <div className="border-t border-neutral-200 px-6 py-3.5 bg-neutral-50 flex flex-col sm:flex-row items-center justify-between gap-3 shrink-0">
          <div className="text-xs max-w-md">
            {error ? (
              <div className="p-2 px-3 bg-red-100 border border-red-300 rounded-lg text-red-700 font-bold flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
                <span className="truncate">{error}</span>
              </div>
            ) : (
              <div className="text-neutral-600 flex flex-wrap items-center gap-2">
                <span>Tổng: <strong>{totalRooms} phòng</strong> ({nights} đêm)</span>
                <span>•</span>
                <span>Cọc: <strong className="text-red-600">{depositRequired.toLocaleString('vi-VN')} đ</strong> (50%)</span>
              </div>
            )}
          </div>

          <div className="flex items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={handleClose}
              disabled={isSubmitting}
              className="h-10 px-5 rounded-xl border border-neutral-300 font-bold text-xs text-neutral-700 hover:bg-neutral-100 transition-colors cursor-pointer"
            >
              Hủy bỏ
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="h-10 px-6 rounded-xl bg-red-600 hover:bg-red-700 text-white font-bold text-xs uppercase tracking-wider transition-colors shadow-xs disabled:opacity-50 disabled:cursor-not-allowed cursor-pointer flex items-center gap-2"
            >
              {isSubmitting ? (
                <>
                  <Loader2 className="w-4 h-4 animate-spin" />
                  Đang khởi tạo...
                </>
              ) : isShortLeadWithin3Days ? (
                'Tạo Hợp Đồng & Giữ Phòng'
              ) : (
                'Tạo Hợp Đồng & Giữ Phòng 3 Ngày'
              )}
            </button>
          </div>
        </div>
      </form>
    </div>
  </div>
);
};
