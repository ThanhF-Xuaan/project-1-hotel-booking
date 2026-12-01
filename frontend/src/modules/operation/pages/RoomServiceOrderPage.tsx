import React, { useState, useEffect, useCallback } from 'react';
import {
  BellRing,
  Search,
  ShoppingCart,
  Plus,
  Minus,
  Trash2,
  CheckCircle2,
  Clock,
  Send,
  Utensils,
  Sparkles,
  RefreshCw,
  AlertCircle,
  BedDouble,
  Building2,
} from 'lucide-react';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import Select from '../../../core/components/ui/Select';
import { Modal, ConfirmModal } from '../../../core/components/ui/Modal';
import { hasAnyRole } from '../../auth/utils/token.utils';
import { loadLodgingHotels } from '../services/lodging.service';
import { operationService } from '../services/operation.service';
import bookingService from '../../booking/services/booking.service';
import { groupBookingService } from '../../booking/services/groupBooking.service';
import type { GroupContractResponse } from '../../booking/types/groupBooking.types';
import type {
  MenuResponse,
  ServiceOrderPaymentMethod,
  ServiceOrderResponse,
  ServiceOrderStatus,
} from '../types/operation.types';

export interface BookedRoomOption {
  id: number; // bookingRoomId (unique per booking room)
  bookingRoomId: number;
  roomInstanceId: number;
  roomNumber: string;
  hotelId: number;
  hotelName: string;
  roomTypeName?: string;
  bookingId: number;
  bookingNumber: string;
  guestName: string;
  currentStatus: string;
}

type HotelOption = { id: number; name: string };

interface QuantityStepperInputProps {
  value: number;
  max?: number;
  ariaLabel: string;
  onCommit: (nextQuantity: number) => void;
  className?: string;
}

/**
 * Allows direct integer entry alongside +/- stepper buttons without fighting backspace edits.
 */
const QuantityStepperInput: React.FC<QuantityStepperInputProps> = ({
  value,
  max,
  ariaLabel,
  onCommit,
  className = '',
}) => {
  const [isFocused, setIsFocused] = useState(false);
  const [draft, setDraft] = useState('');

  const handleFocus = (e: React.FocusEvent<HTMLInputElement>) => {
    setDraft(String(value));
    setIsFocused(true);
    e.currentTarget.select();
  };

  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const digitsOnly = e.target.value.replace(/\D/g, '');
    if (digitsOnly === '') {
      setDraft('');
      return;
    }
    const parsed = Number.parseInt(digitsOnly, 10);
    if (Number.isNaN(parsed)) {
      return;
    }
    const clamped = max !== undefined ? Math.min(parsed, max) : parsed;
    setDraft(clamped > 0 ? String(clamped) : '');
    if (clamped >= 1) {
      onCommit(clamped);
    }
  };

  const handleBlur = () => {
    const parsed = Number.parseInt(draft, 10);
    if (!Number.isNaN(parsed) && parsed >= 1) {
      const clamped = max !== undefined ? Math.min(parsed, max) : parsed;
      if (clamped >= 1) {
        onCommit(clamped);
      }
    }
    setIsFocused(false);
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter') {
      e.currentTarget.blur();
    } else if (e.key === 'Escape') {
      setDraft(String(value));
      setIsFocused(false);
      e.currentTarget.blur();
    }
  };

  return (
    <input
      type="text"
      inputMode="numeric"
      pattern="[0-9]*"
      aria-label={ariaLabel}
      value={isFocused ? draft : String(value)}
      onFocus={handleFocus}
      onChange={handleChange}
      onBlur={handleBlur}
      onKeyDown={handleKeyDown}
      className={`w-10 text-center text-xs bg-transparent focus:outline-none focus:bg-white/90 ${className}`}
    />
  );
};

const hotelSelectStyle =
  'w-full sm:w-72 h-10 md:h-12 rounded-xl border border-neutral-300 bg-white px-3 text-sm font-semibold text-neutral-900 focus:outline-none focus:ring-2 focus:ring-red-600 focus:border-red-600';

export const RoomServiceOrderPage: React.FC = () => {
  const isChainAdmin = hasAnyRole(['CHAIN_ADMIN']);
  const [hotels, setHotels] = useState<HotelOption[]>([]);
  const [selectedHotelId, setSelectedHotelId] = useState<number | undefined>(undefined);
  const [hotelLoadError, setHotelLoadError] = useState('');

  const [orderMode, setOrderMode] = useState<'ROOM' | 'CONTRACT' | 'WALK_IN'>('ROOM');
  const [paymentMethod, setPaymentMethod] = useState<ServiceOrderPaymentMethod>('POST_TO_ROOM');

  // Destination: Chỉ các phòng đã được tạo đơn hàng thuộc khách sạn đang chọn
  const [selectedBookingRoomId, setSelectedBookingRoomId] = useState<number | ''>('');
  const [roomList, setRoomList] = useState<BookedRoomOption[]>([]);
  const [isLoadingRooms, setIsLoadingRooms] = useState(false);

  // Destination 2: Hợp đồng đoàn (TC_GIT_009 - Tiệc/Hội nghị ghi nợ Master Folio)
  const [contractId, setContractId] = useState<number | ''>('');
  const [contractList, setContractList] = useState<GroupContractResponse[]>([]);
  const [isLoadingContracts, setIsLoadingContracts] = useState(false);

  // Menu items list (lọc đúng theo hotelId đang chọn để tránh trùng thực đơn giữa các chi nhánh)
  const [menuItems, setMenuItems] = useState<MenuResponse[]>([]);
  const [searchKeyword, setSearchKeyword] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | 'PRODUCT' | 'SERVICE'>('ALL');
  const [isLoadingMenu, setIsLoadingMenu] = useState(false);

  // Cart
  const [cart, setCart] = useState<{ item: MenuResponse; quantity: number }[]>([]);
  const [isPlacingOrder, setIsPlacingOrder] = useState(false);
  const [isConfirmOrderModalOpen, setIsConfirmOrderModalOpen] = useState(false);
  const [orderSuccessMessage, setOrderSuccessMessage] = useState('');
  const [orderErrorMessage, setOrderErrorMessage] = useState('');

  // Cancel order modal
  const [orderToCancel, setOrderToCancel] = useState<ServiceOrderResponse | null>(null);
  const [isCancellingOrder, setIsCancellingOrder] = useState(false);

  // Recent Orders list
  const [recentOrders, setRecentOrders] = useState<ServiceOrderResponse[]>([]);
  const [isLoadingOrders, setIsLoadingOrders] = useState(false);

  // Load hotel scope (CHAIN_ADMIN chọn theo chi nhánh; nhân sự cơ sở tự động khóa theo khách sạn được phân công)
  useEffect(() => {
    const controller = new AbortController();
    void loadLodgingHotels(isChainAdmin, controller.signal).then(
      (list) => {
        if (controller.signal.aborted) return;
        setHotels(list);
        if (list.length > 0) {
          setHotelLoadError('');
          setSelectedHotelId((prev) => (prev && list.some((h) => h.id === prev) ? prev : list[0].id));
        } else {
          setHotelLoadError(
            isChainAdmin ? 'Chưa có khách sạn nào trong hệ thống.' : 'Tài khoản chưa được gán khách sạn làm việc.'
          );
        }
      },
      () => {
        if (!controller.signal.aborted) {
          setHotelLoadError('Không thể tải danh sách khách sạn được cấp quyền.');
        }
      }
    );
    return () => controller.abort();
  }, [isChainAdmin]);

  const activeHotel = hotels.find((h) => h.id === selectedHotelId);

  const handleHotelChange = (nextHotelId: number) => {
    setSelectedHotelId(nextHotelId);
    setSelectedBookingRoomId('');
    setContractId('');
    setCart([]);
    setOrderSuccessMessage('');
    setOrderErrorMessage('');
  };

  const fetchMenuItems = useCallback(async () => {
    if (!selectedHotelId) return;
    setIsLoadingMenu(true);
    try {
      const res = await operationService.getMenus({
        hotelId: selectedHotelId,
        name: searchKeyword.trim() || undefined,
        menuType: categoryFilter === 'ALL' ? undefined : categoryFilter,
        status: 'ACTIVE',
        pageSize: 60,
      });
      setMenuItems(res.content || []);
    } catch (err) {
      console.error('Failed to load menu items:', err);
    } finally {
      setIsLoadingMenu(false);
    }
  }, [selectedHotelId, searchKeyword, categoryFilter]);

  const fetchRecentOrders = useCallback(async () => {
    if (!selectedHotelId) return;
    setIsLoadingOrders(true);
    try {
      const res = await operationService.getServiceOrders({
        hotelId: selectedHotelId,
        pageSize: 10,
      });
      setRecentOrders(res.content || []);
    } catch (err) {
      console.error('Failed to fetch recent orders:', err);
    } finally {
      setIsLoadingOrders(false);
    }
  }, [selectedHotelId]);

  const fetchRooms = useCallback(async () => {
    if (!selectedHotelId) return;
    setIsLoadingRooms(true);
    try {
      const res = await bookingService.filter({ hotelId: selectedHotelId, size: 100 });
      const bookings = res?.result?.content || [];

      const bookedRoomsMap = new Map<number, BookedRoomOption>();

      for (const b of bookings) {
        if (b.status === 'CANCELLED' || b.hotelId !== selectedHotelId) continue;

        for (const detail of b.bookingDetails || []) {
          for (const room of detail.bookingRooms || []) {
            if (
              room.id &&
              room.roomInstanceId &&
              room.status !== 'CANCELLED' &&
              room.status !== 'CHECKED_OUT'
            ) {
              bookedRoomsMap.set(room.id, {
                id: room.id,
                bookingRoomId: room.id,
                roomInstanceId: room.roomInstanceId,
                roomNumber: room.roomNumber || String(room.roomInstanceId),
                hotelId: b.hotelId,
                hotelName: b.hotelName,
                roomTypeName: detail.roomTypeName,
                bookingId: b.id,
                bookingNumber: b.bookingNumber,
                guestName: b.guestName || b.guestPhone,
                currentStatus: room.status === 'CHECKED_IN' ? 'Đang ở' : 'Đã đặt phòng',
              });
            }
          }
        }
      }

      const activeList = Array.from(bookedRoomsMap.values()).sort((a, b) => {
        if (a.currentStatus !== b.currentStatus) {
          return a.currentStatus === 'Đang ở' ? -1 : 1;
        }
        return b.bookingId - a.bookingId;
      });
      setRoomList(activeList);
      if (activeList.length > 0) {
        setSelectedBookingRoomId((prev) => (activeList.some((r) => r.bookingRoomId === prev) ? prev : activeList[0].bookingRoomId));
      } else {
        setSelectedBookingRoomId('');
      }
    } catch (err) {
      console.error('Failed to load booked rooms:', err);
    } finally {
      setIsLoadingRooms(false);
    }
  }, [selectedHotelId]);

  const fetchContracts = useCallback(async () => {
    if (!selectedHotelId) return;
    setIsLoadingContracts(true);
    try {
      const res = await groupBookingService.filter({ hotelId: selectedHotelId, page: 0, pageSize: 100 });
      const eligible = (res?.result?.content || []).filter(
        (c) =>
          c.hotelId === selectedHotelId &&
          ['IN_HOUSE', 'ROOMING_LIST_ATTACHED', 'DEPOSIT_PAID'].includes(c.status)
      );
      setContractList(eligible);
      if (eligible.length > 0) {
        setContractId((prev) => (eligible.some((c) => c.id === prev) ? prev : eligible[0].id));
      } else {
        setContractId('');
      }
    } catch (err) {
      console.error('Failed to load active group contracts:', err);
    } finally {
      setIsLoadingContracts(false);
    }
  }, [selectedHotelId]);

  useEffect(() => {
    if (!selectedHotelId) return;
    let isMounted = true;
    const init = async () => {
      if (isMounted) {
        await Promise.all([fetchRooms(), fetchContracts(), fetchMenuItems(), fetchRecentOrders()]);
      }
    };
    void init();
    return () => {
      isMounted = false;
    };
  }, [selectedHotelId, fetchRooms, fetchContracts, fetchMenuItems, fetchRecentOrders]);

  const addToCart = (item: MenuResponse) => {
    setCart((prev) => {
      const existing = prev.find((c) => c.item.id === item.id);
      if (existing) {
        return prev.map((c) =>
          c.item.id === item.id ? { ...c, quantity: c.quantity + 1 } : c
        );
      }
      return [...prev, { item, quantity: 1 }];
    });
  };

  const updateQuantity = (itemId: number, delta: number) => {
    setCart((prev) =>
      prev
        .map((c) => {
          if (c.item.id === itemId) {
            const newQty = c.quantity + delta;
            return newQty > 0 ? { ...c, quantity: newQty } : null;
          }
          return c;
        })
        .filter(Boolean) as { item: MenuResponse; quantity: number }[]
    );
  };

  const setQuantity = (itemId: number, nextQuantity: number) => {
    setCart((prev) =>
      prev.map((c) => {
        if (c.item.id !== itemId) return c;
        const maxQty =
          c.item.menuType === 'PRODUCT' ? Math.max(1, c.item.stockQuantity ?? 1) : undefined;
        const normalized = Math.max(1, Math.floor(nextQuantity));
        const clamped = maxQty !== undefined ? Math.min(normalized, maxQty) : normalized;
        return { ...c, quantity: clamped };
      })
    );
  };

  const removeFromCart = (itemId: number) => {
    setCart((prev) => prev.filter((c) => c.item.id !== itemId));
  };

  // Subtotal, Service fee (5%), Dynamic VAT, Grand Total calculation
  const subTotal = cart.reduce((sum, c) => sum + c.item.basePrice * c.quantity, 0);
  const serviceFeeAmount = Math.round(subTotal * 0.05);
  const taxableAmount = subTotal + serviceFeeAmount;
  const vatAmount = cart.reduce((sum, c) => {
    const lineSubtotal = c.item.basePrice * c.quantity;
    const lineServiceFee = Math.round(lineSubtotal * 0.05);
    const lineTaxable = lineSubtotal + lineServiceFee;
    const rate = Number(c.item.vatRate ?? 8);
    return sum + Math.round(lineTaxable * (rate / 100));
  }, 0);
  const grandTotal = taxableAmount + vatAmount;

  const vatRates = Array.from(new Set(cart.map((c) => Number(c.item.vatRate ?? 8)))).sort((a, b) => a - b);
  const vatRateLabel =
    vatRates.length === 1
      ? `Thuế GTGT (VAT ${vatRates[0]}%):`
      : vatRates.length > 1
      ? `Thuế GTGT (VAT ${vatRates.join('%, ')}%):`
      : 'Thuế GTGT (VAT):';

  const selectedRoom = roomList.find((r) => r.bookingRoomId === selectedBookingRoomId);
  const selectedContract = contractList.find((c) => c.id === contractId);

  const handleModeChange = (mode: 'ROOM' | 'CONTRACT' | 'WALK_IN') => {
    setOrderMode(mode);
    if (mode === 'CONTRACT') {
      setPaymentMethod('POST_TO_MASTER');
    } else if (mode === 'WALK_IN') {
      setPaymentMethod('CASH');
    } else {
      setPaymentMethod('POST_TO_ROOM');
    }
  };

  const handleConfirmPlaceOrder = async () => {
    if (cart.length === 0) return;
    if (orderMode === 'ROOM' && !selectedRoom) return;
    if (orderMode === 'CONTRACT' && !selectedContract) return;
    if (orderMode === 'WALK_IN' && !selectedHotelId) return;

    setIsPlacingOrder(true);
    setOrderSuccessMessage('');
    setOrderErrorMessage('');

    try {
      const payload =
        orderMode === 'CONTRACT' && selectedContract
          ? {
              hotelId: selectedContract.hotelId,
              referenceType: 'CONTRACT' as const,
              referenceId: selectedContract.id,
              paymentMethod,
              items: cart.map((c) => ({
                menuId: c.item.id,
                quantity: c.quantity,
              })),
            }
          : orderMode === 'WALK_IN'
            ? {
                hotelId: selectedHotelId,
                referenceType: 'WALK_IN' as const,
                paymentMethod: 'CASH' as const,
                items: cart.map((c) => ({
                  menuId: c.item.id,
                  quantity: c.quantity,
                })),
              }
            : {
                referenceType: 'BOOKING_ROOM' as const,
                referenceId: selectedRoom!.bookingRoomId,
                roomInstanceId: selectedRoom!.roomInstanceId,
                bookingId: selectedRoom!.bookingId,
                paymentMethod,
                items: cart.map((c) => ({
                  menuId: c.item.id,
                  quantity: c.quantity,
                })),
              };

      const res = await operationService.createServiceOrder(payload);

      setOrderSuccessMessage(
        orderMode === 'CONTRACT'
          ? `Đã tạo đơn tiệc đoàn #${res.orderNumber} thành công và ${paymentMethod === 'POST_TO_MASTER' ? 'ghi nợ Master Folio hợp đồng!' : 'ghi nhận thanh toán tại quầy!'}`
          : orderMode === 'WALK_IN'
            ? `Đã tạo đơn bán lẻ #${res.orderNumber} (CASH - PAID) tại quầy, tách bạch hoàn toàn khỏi Folio phòng!`
            : paymentMethod === 'CASH'
              ? `Đã tạo đơn #${res.orderNumber} thanh toán tiền mặt (CASH - PAID) tại quầy!`
              : `Đã tạo đơn dịch vụ #${res.orderNumber} thành công và tự động đẩy vào Sub-Folio phòng!`
      );
      setCart([]);
      setIsConfirmOrderModalOpen(false);
      fetchRecentOrders();
      fetchMenuItems(); // Refresh stock
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message || 'Có lỗi xảy ra khi tạo đơn dịch vụ';
      setOrderErrorMessage(msg);
      setIsConfirmOrderModalOpen(false);
    } finally {
      setIsPlacingOrder(false);
    }
  };

  const handleConfirmCancelOrder = async () => {
    if (!orderToCancel) return;
    setIsCancellingOrder(true);
    setOrderSuccessMessage('');
    setOrderErrorMessage('');

    try {
      await operationService.updateServiceOrderStatus(orderToCancel.id, 'CANCELLED');
      setOrderSuccessMessage(`Đã hủy đơn ${orderToCancel.orderNumber} thành công! Kho đã được hoàn trả và bút toán bù âm đã được ghi nhận trên Folio.`);
      setOrderToCancel(null);
      fetchRecentOrders();
      fetchMenuItems();
    } catch (err: unknown) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message || 'Không thể hủy đơn dịch vụ này';
      setOrderErrorMessage(msg);
      setOrderToCancel(null);
    } finally {
      setIsCancellingOrder(false);
    }
  };

  const handleUpdateOrderStatus = async (orderId: number, status: ServiceOrderStatus) => {
    try {
      await operationService.updateServiceOrderStatus(orderId, status);
      fetchRecentOrders();
      fetchMenuItems();
    } catch (err) {
      console.error('Update status failed:', err);
    }
  };

  const formatVND = (amount: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount);

  return (
    <div className="space-y-6">
      {/* Unified Enterprise Header + Bộ chọn Khách sạn */}
      <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-2xs flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-start gap-3">
          <div className="w-11 h-11 rounded-xl bg-red-50 border border-red-100 flex items-center justify-center shrink-0">
            <BellRing className="w-6 h-6 text-red-600" />
          </div>
          <div>
            <h1 className="text-xl md:text-2xl font-bold text-neutral-900 tracking-tight">
              Gọi Dịch Vụ Phòng & POS
            </h1>
            <p className="text-sm text-neutral-500 mt-0.5">
              Đặt món ăn, minibar, dịch vụ phòng, bán lẻ tại quầy (CASH) hoặc tiệc đoàn — tự động trừ kho & đồng bộ sổ cái theo chi nhánh
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {isChainAdmin ? (
            <div>
              <label htmlFor="pos-hotel-select" className="block text-[11px] font-bold uppercase tracking-wider text-neutral-500 mb-1">
                Khách sạn phục vụ
              </label>
              <select
                id="pos-hotel-select"
                className={hotelSelectStyle}
                value={selectedHotelId ?? ''}
                disabled={hotels.length === 0}
                onChange={(e) => handleHotelChange(Number(e.target.value))}
              >
                {hotels.length === 0 ? (
                  <option value="">Đang tải khách sạn...</option>
                ) : (
                  hotels.map((h) => (
                    <option key={h.id} value={h.id}>
                      {h.name}
                    </option>
                  ))
                )}
              </select>
            </div>
          ) : activeHotel ? (
            <div className="inline-flex items-center gap-2 px-3.5 py-2.5 rounded-xl bg-neutral-50 border border-neutral-200 text-sm">
              <Building2 className="w-4 h-4 text-red-600 shrink-0" />
              <span className="font-semibold text-neutral-900">{activeHotel.name}</span>
            </div>
          ) : null}
        </div>
      </div>

      {hotelLoadError && (
        <div role="alert" className="p-4 bg-rose-50 border border-rose-200 rounded-xl text-rose-800 text-sm flex items-center gap-2">
          <AlertCircle className="w-5 h-5 text-rose-600 shrink-0" />
          {hotelLoadError}
        </div>
      )}

      {/* Destination Selector: Room Service (Phòng) hoặc Tạo Đơn Tiệc Đoàn (Master Folio) */}
      <div className="bg-white p-4 rounded-2xl border border-neutral-200 shadow-xs space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-neutral-100 pb-3">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => handleModeChange('ROOM')}
              className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold transition-colors cursor-pointer ${
                orderMode === 'ROOM'
                  ? 'bg-neutral-900 text-white shadow-xs'
                  : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
              }`}
            >
              <BedDouble className="w-4 h-4 text-red-500" />
              Đơn Room Service (Theo phòng)
            </button>
            <button
              type="button"
              onClick={() => handleModeChange('CONTRACT')}
              className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold transition-colors cursor-pointer ${
                orderMode === 'CONTRACT'
                  ? 'bg-red-600 text-white shadow-xs'
                  : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
              }`}
            >
              <Building2 className="w-4 h-4" />
              Tạo Đơn Tiệc Đoàn (Master Folio)
            </button>
            <button
              type="button"
              onClick={() => handleModeChange('WALK_IN')}
              className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-xs font-bold transition-colors cursor-pointer ${
                orderMode === 'WALK_IN'
                  ? 'bg-neutral-900 text-white shadow-xs'
                  : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
              }`}
            >
              <ShoppingCart className="w-4 h-4 text-red-500" />
              Khách vãng lai / Bán lẻ (WALK-IN)
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="font-semibold text-neutral-600">Phương thức hạch toán:</span>
            {orderMode === 'WALK_IN' ? (
              <span className="px-3 py-1.5 rounded-lg font-bold border bg-neutral-900 text-white border-neutral-900">
                Tiền mặt tại quầy (CASH · Không ghi Folio)
              </span>
            ) : orderMode === 'CONTRACT' ? (
              <>
                <button
                  type="button"
                  onClick={() => setPaymentMethod('POST_TO_MASTER')}
                  className={`px-3 py-1.5 rounded-lg font-bold border cursor-pointer transition-colors ${
                    paymentMethod === 'POST_TO_MASTER'
                      ? 'bg-red-50 text-red-700 border-red-600'
                      : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-50'
                  }`}
                >
                  GHI NỢ HỢP ĐỒNG ĐOÀN (POST TO MASTER)
                </button>
                <button
                  type="button"
                  onClick={() => setPaymentMethod('CASH')}
                  className={`px-3 py-1.5 rounded-lg font-bold border cursor-pointer transition-colors ${
                    paymentMethod === 'CASH'
                      ? 'bg-neutral-900 text-white border-neutral-900'
                      : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-50'
                  }`}
                >
                  Tiền mặt tại quầy (CASH)
                </button>
              </>
            ) : (
              <>
                <button
                  type="button"
                  onClick={() => setPaymentMethod('POST_TO_ROOM')}
                  className={`px-3 py-1.5 rounded-lg font-bold border cursor-pointer transition-colors ${
                    paymentMethod === 'POST_TO_ROOM'
                      ? 'bg-red-50 text-red-700 border-red-600'
                      : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-50'
                  }`}
                >
                  GHI NỢ VÀO PHÒNG (POST TO ROOM)
                </button>
                <button
                  type="button"
                  onClick={() => setPaymentMethod('CASH')}
                  className={`px-3 py-1.5 rounded-lg font-bold border cursor-pointer transition-colors ${
                    paymentMethod === 'CASH'
                      ? 'bg-neutral-900 text-white border-neutral-900'
                      : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-50'
                  }`}
                >
                  Tiền mặt (CASH)
                </button>
              </>
            )}
          </div>
        </div>

        {orderMode === 'WALK_IN' ? (
          <div className="flex flex-wrap items-center gap-3 text-xs text-neutral-700 bg-neutral-50 px-3.5 py-2.5 rounded-xl border border-neutral-200">
            <span className="font-semibold text-neutral-900">Đơn bán lẻ trực tiếp tại quầy (WALK-IN):</span>
            <span>Khách sạn: <strong className="text-red-700">{activeHotel?.name || 'Đang chọn'}</strong></span>
            <span>•</span>
            <span>Hạch toán thanh toán ngay bằng <strong>Tiền mặt (CASH)</strong>, hoàn toàn không ghi nợ vào Folio phòng hay Master Folio (TC_GIT_012).</span>
          </div>
        ) : orderMode === 'ROOM' ? (
          <div className="flex flex-wrap items-center gap-4">
            <div className="text-sm font-semibold text-neutral-800 shrink-0">Phòng nhận dịch vụ:</div>
            <div className="w-full md:w-[28rem]">
              <Select<number | ''>
                value={selectedBookingRoomId}
                onChange={(val) => setSelectedBookingRoomId(val ? Number(val) : '')}
                disabled={isLoadingRooms || !selectedHotelId}
                placeholder={roomList.length === 0 ? 'Chưa có phòng nào tại khách sạn này' : 'Chọn phòng đã tạo đơn hàng'}
                options={[
                  {
                    value: '',
                    label: roomList.length === 0 ? 'Chưa có phòng nào tại khách sạn này' : 'Chọn phòng đã tạo đơn hàng',
                    disabled: true,
                  },
                  ...roomList.map((room) => ({
                    value: room.bookingRoomId,
                    label: `Phòng ${room.roomNumber} (${room.roomTypeName || 'Tiêu chuẩn'}) — ${room.currentStatus} [${room.bookingNumber}]`,
                  })),
                ]}
                size="lg"
              />
            </div>
            {selectedRoom ? (
              <div className="text-xs text-neutral-600 bg-neutral-50 px-3.5 py-2.5 rounded-xl border border-neutral-200 flex flex-wrap items-center gap-3">
                <span>Số phòng: <strong className="text-neutral-900 font-bold">Phòng {selectedRoom.roomNumber}</strong></span>
                <span>•</span>
                <span>Booking: <strong className="text-neutral-900 font-mono font-bold">{selectedRoom.bookingNumber}</strong></span>
                <span>•</span>
                <span>Khách: <strong className="text-neutral-900">{selectedRoom.guestName}</strong></span>
                <span>•</span>
                <span>
                  Trạng thái:{' '}
                  <strong className={selectedRoom.currentStatus === 'Đang ở' ? 'text-blue-700' : 'text-emerald-700'}>
                    {selectedRoom.currentStatus}
                  </strong>
                </span>
              </div>
            ) : (
              roomList.length === 0 && selectedHotelId && (
                <span className="text-xs text-amber-700 bg-amber-50 border border-amber-200 px-3 py-1.5 rounded-lg">
                  Chưa có phòng đang ở / đã đặt tại {activeHotel?.name || 'khách sạn này'}.
                </span>
              )
            )}
          </div>
        ) : (
          <div className="flex flex-wrap items-center gap-4">
            <div className="text-sm font-semibold text-neutral-800 shrink-0">Hợp đồng đoàn áp dụng:</div>
            <div className="w-full md:w-[28rem]">
              <Select<number | ''>
                value={contractId}
                onChange={(val) => setContractId(val ? Number(val) : '')}
                disabled={isLoadingContracts || !selectedHotelId}
                placeholder={contractList.length === 0 ? 'Chưa có hợp đồng đoàn tại khách sạn này' : 'Chọn hợp đồng đoàn'}
                options={[
                  {
                    value: '',
                    label: contractList.length === 0 ? 'Chưa có hợp đồng đoàn tại khách sạn này' : 'Chọn hợp đồng đoàn',
                    disabled: true,
                  },
                  ...contractList.map((c) => ({
                    value: c.id,
                    label: `${c.contractNumber} — ${c.groupName} (${c.status})`,
                  })),
                ]}
                size="lg"
              />
            </div>
            {selectedContract ? (
              <div className="text-xs text-neutral-600 bg-red-50/50 px-3.5 py-2.5 rounded-xl border border-red-200 flex flex-wrap items-center gap-3">
                <span>Hợp đồng: <strong className="text-neutral-900 font-mono font-bold">{selectedContract.contractNumber}</strong></span>
                <span>•</span>
                <span>Đoàn: <strong className="text-neutral-900">{selectedContract.groupName}</strong></span>
                {selectedContract.masterFolioNumber && (
                  <>
                    <span>•</span>
                    <span>Master Folio: <strong className="text-red-700 font-mono font-bold">{selectedContract.masterFolioNumber}</strong></span>
                  </>
                )}
              </div>
            ) : (
              contractList.length === 0 && selectedHotelId && (
                <span className="text-xs text-amber-700 bg-amber-50 border border-amber-200 px-3 py-1.5 rounded-lg">
                  Chưa có hợp đồng đoàn (Đã cọc / Đã gắn danh sách / IN_HOUSE) tại {activeHotel?.name || 'khách sạn này'}.
                </span>
              )
            )}
          </div>
        )}
      </div>

      {orderSuccessMessage && (
        <div className="p-4 bg-emerald-50 border border-emerald-200 rounded-xl text-emerald-800 text-sm flex items-center gap-2">
          <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
          {orderSuccessMessage}
        </div>
      )}

      {orderErrorMessage && (
        <div className="p-4 bg-rose-50 border border-rose-200 rounded-xl text-rose-800 text-sm flex items-center gap-2">
          <AlertCircle className="w-5 h-5 text-rose-600 shrink-0" />
          {orderErrorMessage}
        </div>
      )}

      {/* Main Grid: Left Catalog, Right Order Cart */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Left Column: Menu Catalog (2 cols wide) */}
        <div className="lg:col-span-2 space-y-4">
          {/* Filter tabs & Search */}
          <div className="bg-white p-4 rounded-2xl border border-neutral-200 shadow-xs flex flex-wrap items-center justify-between gap-4">
            <div className="flex gap-2">
              <button
                onClick={() => setCategoryFilter('ALL')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${categoryFilter === 'ALL'
                  ? 'bg-red-600 text-white'
                  : 'bg-neutral-100 text-neutral-600 hover:bg-neutral-200'
                  }`}
              >
                Tất cả danh mục
              </button>
              <button
                onClick={() => setCategoryFilter('PRODUCT')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors flex items-center gap-1.5 ${categoryFilter === 'PRODUCT'
                  ? 'bg-red-600 text-white'
                  : 'bg-neutral-100 text-neutral-600 hover:bg-neutral-200'
                  }`}
              >
                <Utensils className="w-3.5 h-3.5" />
                Đồ ăn & Minibar
              </button>
              <button
                onClick={() => setCategoryFilter('SERVICE')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors flex items-center gap-1.5 ${categoryFilter === 'SERVICE'
                  ? 'bg-red-600 text-white'
                  : 'bg-neutral-100 text-neutral-600 hover:bg-neutral-200'
                  }`}
              >
                <Sparkles className="w-3.5 h-3.5" />
                Dịch vụ phòng
              </button>
            </div>
            <div className="w-64">
              <Input
                placeholder="Tìm món/dịch vụ..."
                value={searchKeyword}
                onChange={(e) => setSearchKeyword(e.target.value)}
                leftIcon={<Search className="w-4 h-4 text-neutral-400" />}
              />
            </div>
          </div>

          {/* Catalog Items Grid */}
          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
            {isLoadingMenu ? (
              <div className="col-span-full py-16 text-center text-neutral-400">
                Đang tải thực đơn phục vụ...
              </div>
            ) : menuItems.length === 0 ? (
              <div className="col-span-full py-16 text-center text-neutral-400">
                Không có món hoặc dịch vụ nào trong danh mục này.
              </div>
            ) : (
              menuItems.map((item) => {
                const inCartQty = cart.find((c) => c.item.id === item.id)?.quantity ?? 0;
                const outOfStock = item.menuType === 'PRODUCT' && (item.stockQuantity ?? 0) <= 0;
                const maxedStock = item.menuType === 'PRODUCT' && inCartQty >= (item.stockQuantity ?? 0);
                return (
                  <div
                    key={item.id}
                    className={`bg-white p-4 rounded-2xl border transition-all flex flex-col justify-between ${
                      inCartQty > 0
                        ? 'border-red-500 ring-1 ring-red-200 shadow-xs'
                        : 'border-neutral-200 hover:border-red-300 hover:shadow-xs'
                    }`}
                  >
                    <div>
                      <div className="flex justify-between items-start gap-2 mb-2">
                        <span className="text-[11px] font-bold text-neutral-500 uppercase tracking-wider">
                          {item.menuType === 'PRODUCT' ? 'F&B / Minibar' : 'Dịch vụ'}
                        </span>
                        <div className="flex items-center gap-1">
                          {item.vatRate != null && (
                            <span className="text-[10px] font-semibold text-neutral-500 bg-neutral-100 px-1.5 py-0.5 rounded">
                              VAT {item.vatRate}%
                            </span>
                          )}
                          {item.menuType === 'PRODUCT' ? (
                            <span
                              className={`text-[11px] font-bold px-1.5 py-0.5 rounded ${
                                (item.stockQuantity ?? 0) > 0
                                  ? 'bg-emerald-50 text-emerald-700'
                                  : 'bg-rose-50 text-rose-700'
                              }`}
                            >
                              Còn {item.stockQuantity ?? 0}
                            </span>
                          ) : (
                            <span className="text-[11px] font-medium text-neutral-600 bg-neutral-100 px-1.5 py-0.5 rounded">
                              {item.unit || 'Lượt'}
                            </span>
                          )}
                        </div>
                      </div>
                      <h3 className="font-bold text-neutral-900 text-sm line-clamp-2 min-h-[2.5rem]">{item.name}</h3>
                      {item.description && (
                        <p className="text-xs text-neutral-500 mt-1 line-clamp-2">{item.description}</p>
                      )}
                    </div>
                    <div className="mt-4 pt-3 border-t border-neutral-100 flex items-center justify-between gap-2">
                      <span className="font-bold text-red-600 text-base">{formatVND(item.basePrice)}</span>
                      {inCartQty > 0 ? (
                        <div className="flex items-center border border-red-300 rounded-xl bg-red-50/60 overflow-hidden">
                          <button
                            type="button"
                            aria-label={`Giảm số lượng ${item.name}`}
                            onClick={() => updateQuantity(item.id, -1)}
                            className="px-2.5 py-1.5 hover:bg-red-100 text-red-700 cursor-pointer"
                          >
                            <Minus className="w-3.5 h-3.5" />
                          </button>
                          <QuantityStepperInput
                            value={inCartQty}
                            max={
                              item.menuType === 'PRODUCT'
                                ? Math.max(1, item.stockQuantity ?? 1)
                                : undefined
                            }
                            ariaLabel={`Số lượng ${item.name}`}
                            onCommit={(nextQty) => setQuantity(item.id, nextQty)}
                            className="font-extrabold text-red-700 py-1"
                          />
                          <button
                            type="button"
                            aria-label={`Tăng số lượng ${item.name}`}
                            onClick={() => updateQuantity(item.id, 1)}
                            disabled={maxedStock}
                            className="px-2.5 py-1.5 hover:bg-red-100 text-red-700 cursor-pointer disabled:opacity-30"
                          >
                            <Plus className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      ) : (
                        <Button
                          onClick={() => addToCart(item)}
                          disabled={outOfStock}
                          className="text-xs py-1.5 px-3 flex items-center gap-1"
                        >
                          <Plus className="w-3.5 h-3.5" />
                          Thêm
                        </Button>
                      )}
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>

        {/* Right Column: Order Cart (1 col wide) */}
        <div className="bg-white p-5 rounded-2xl border border-neutral-200 shadow-xs flex flex-col justify-between h-fit sticky top-6">
          <div>
            <div className="flex items-center justify-between pb-3 border-b border-neutral-200 mb-3">
              <h2 className="font-bold text-neutral-900 text-lg flex items-center gap-2">
                <ShoppingCart className="w-5 h-5 text-red-600" />
                {orderMode === 'CONTRACT'
                  ? 'Đơn tiệc đoàn'
                  : orderMode === 'WALK_IN'
                    ? 'Đơn bán lẻ tại quầy'
                    : 'Đơn dịch vụ phòng'}
              </h2>
              <span className="text-xs font-semibold px-2.5 py-0.5 bg-red-50 text-red-700 rounded-full">
                {cart.reduce((s, c) => s + c.quantity, 0)} phần ({cart.length} loại)
              </span>
            </div>

            {(selectedRoom || selectedContract || (orderMode === 'WALK_IN' && activeHotel)) && (
              <div className="mb-3 px-3 py-2 rounded-xl bg-neutral-50 border border-neutral-200 text-xs text-neutral-700 flex items-center justify-between gap-2">
                <span className="truncate font-semibold">
                  {orderMode === 'CONTRACT' && selectedContract
                    ? `HĐ ${selectedContract.contractNumber} · ${selectedContract.groupName}`
                    : orderMode === 'WALK_IN'
                      ? `Khách vãng lai · ${activeHotel?.name || 'Quầy lễ tân'}`
                      : selectedRoom
                        ? `Phòng ${selectedRoom.roomNumber} · ${selectedRoom.bookingNumber}`
                        : ''}
                </span>
                <span className="shrink-0 px-1.5 py-0.5 rounded bg-white border border-neutral-200 font-mono text-[10px] font-bold text-red-700">
                  {paymentMethod}
                </span>
              </div>
            )}

            {cart.length === 0 ? (
              <div className="py-12 text-center text-neutral-400 text-sm">
                Chưa có món nào được chọn. Hãy nhấn nút &quot;Thêm&quot; từ danh mục bên trái.
              </div>
            ) : (
              <div className="space-y-3 max-h-[350px] overflow-y-auto pr-1">
                {cart.map((c) => (
                  <div
                    key={c.item.id}
                    className="flex items-center justify-between p-2.5 bg-neutral-50 rounded-xl border border-neutral-200"
                  >
                    <div className="flex-1 min-w-0 pr-2">
                      <div className="font-semibold text-neutral-900 text-xs truncate">{c.item.name}</div>
                      <div className="text-[11px] text-neutral-500">{formatVND(c.item.basePrice)}</div>
                    </div>
                    <div className="flex items-center gap-2">
                      <div className="flex items-center border border-neutral-300 rounded-lg bg-white overflow-hidden">
                        <button
                          type="button"
                          aria-label={`Giảm số lượng ${c.item.name} trong giỏ`}
                          onClick={() => updateQuantity(c.item.id, -1)}
                          className="p-1.5 hover:bg-neutral-100 text-neutral-600 cursor-pointer"
                        >
                          <Minus className="w-3 h-3" />
                        </button>
                        <QuantityStepperInput
                          value={c.quantity}
                          max={
                            c.item.menuType === 'PRODUCT'
                              ? Math.max(1, c.item.stockQuantity ?? 1)
                              : undefined
                          }
                          ariaLabel={`Nhập số lượng ${c.item.name}`}
                          onCommit={(nextQty) => setQuantity(c.item.id, nextQty)}
                          className="font-bold text-neutral-900 py-1"
                        />
                        <button
                          type="button"
                          aria-label={`Tăng số lượng ${c.item.name} trong giỏ`}
                          onClick={() => updateQuantity(c.item.id, 1)}
                          disabled={c.item.menuType === 'PRODUCT' && c.quantity >= (c.item.stockQuantity ?? 0)}
                          className="p-1.5 hover:bg-neutral-100 text-neutral-600 cursor-pointer disabled:opacity-30"
                        >
                          <Plus className="w-3 h-3" />
                        </button>
                      </div>
                      <button
                        type="button"
                        aria-label={`Xóa ${c.item.name} khỏi giỏ`}
                        onClick={() => removeFromCart(c.item.id)}
                        className="text-neutral-400 hover:text-red-600 p-1 cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Pricing Summary */}
          {cart.length > 0 && (
            <div className="mt-6 pt-4 border-t border-neutral-200 space-y-2 text-sm">
              <div className="flex justify-between text-neutral-600 text-xs">
                <span>Tiền hàng gốc:</span>
                <span>{formatVND(subTotal)}</span>
              </div>
              <div className="flex justify-between text-neutral-600 text-xs">
                <span>Phí dịch vụ khách sạn (5%):</span>
                <span>{formatVND(serviceFeeAmount)}</span>
              </div>
              <div className="flex justify-between text-neutral-600 text-xs">
                <span>{vatRateLabel}</span>
                <span>{formatVND(vatAmount)}</span>
              </div>
              <div className="flex justify-between font-bold text-neutral-900 pt-2 border-t border-neutral-100 text-base">
                <span>
                  {orderMode === 'CONTRACT' && paymentMethod === 'POST_TO_MASTER'
                    ? 'Tổng ghi nợ Master Folio:'
                    : orderMode === 'WALK_IN' || paymentMethod === 'CASH'
                      ? 'Tổng thanh toán tại quầy:'
                      : 'Tổng hạch toán Folio:'}
                </span>
                <span className="text-red-600 tabular-nums">{formatVND(grandTotal)}</span>
              </div>

              <Button
                onClick={() => setIsConfirmOrderModalOpen(true)}
                disabled={
                  isPlacingOrder ||
                  cart.length === 0 ||
                  (orderMode === 'ROOM'
                    ? !selectedBookingRoomId
                    : orderMode === 'CONTRACT'
                      ? !contractId
                      : !selectedHotelId)
                }
                className="w-full mt-4 flex items-center justify-center gap-2 h-12 rounded-xl bg-red-600 hover:bg-red-700 text-white font-semibold shadow-xs cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
              >
                <Send className="w-4 h-4" />
                {orderMode === 'CONTRACT'
                  ? 'Xác nhận Đơn Tiệc Đoàn'
                  : orderMode === 'WALK_IN' || paymentMethod === 'CASH'
                    ? 'Xác nhận Đơn Hàng (Tiền mặt)'
                    : 'Xác nhận đặt đơn & Ghi Folio'}
              </Button>
            </div>
          )}
        </div>
      </div>

      {/* Bottom Section: Active Service Orders List */}
      <div className="bg-white rounded-2xl border border-neutral-200 p-5 shadow-xs space-y-4">
        <div className="flex justify-between items-center">
          <h2 className="text-lg font-bold text-neutral-900 flex items-center gap-2">
            <Clock className="w-5 h-5 text-red-600" />
            Đơn dịch vụ phòng vừa tạo gần đây (Live Service Orders)
          </h2>
          <Button variant="secondary" onClick={fetchRecentOrders} className="text-xs py-1.5 flex items-center gap-1.5">
            <RefreshCw className="w-3.5 h-3.5" />
            Làm mới đơn
          </Button>
        </div>

        <div className="overflow-x-auto rounded-xl border border-neutral-200">
          <table className="w-full text-left border-collapse text-sm">
            <thead>
              <tr className="bg-neutral-900 text-white font-bold text-xs uppercase tracking-wider">
                <th className="py-3 px-4">Mã Đơn</th>
                <th className="py-3 px-4">Đối tượng / Phòng</th>
                <th className="py-3 px-4">Các món gọi</th>
                <th className="py-3 px-4">Tổng tiền & Thanh toán</th>
                <th className="py-3 px-4">Trạng thái</th>
                <th className="py-3 px-4 text-right">Chuyển trạng thái</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-200">
              {isLoadingOrders ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-neutral-400">
                    Đang tải danh sách đơn...
                  </td>
                </tr>
              ) : recentOrders.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-neutral-400">
                    Chưa có đơn dịch vụ phòng nào.
                  </td>
                </tr>
              ) : (
                recentOrders.map((order) => (
                  <tr key={order.id} className="hover:bg-neutral-50 transition-colors">
                    <td className="py-3 px-4 font-bold text-neutral-900">{order.orderNumber}</td>
                    <td className="py-3 px-4">
                      {order.referenceType === 'CONTRACT' ? (
                        <>
                          <div className="font-semibold text-red-700 flex items-center gap-1.5">
                            <span>HĐ {order.contractNumber || `#${order.referenceId ?? ''}`}</span>
                            <span className="px-1.5 py-0.5 text-[10px] rounded bg-red-50 border border-red-200 font-bold">
                              {order.paymentMethod === 'POST_TO_MASTER' ? 'MASTER FOLIO' : order.paymentMethod || 'MASTER'}
                            </span>
                          </div>
                          <div className="text-xs text-neutral-500">
                            {order.groupName || 'Đoàn hội nghị / Tiệc'}
                          </div>
                        </>
                      ) : order.referenceType === 'WALK_IN' ? (
                        <>
                          <div className="font-semibold text-neutral-900 flex items-center gap-1.5">
                            <span>Khách vãng lai / Bán lẻ</span>
                            <span className="px-1.5 py-0.5 text-[10px] rounded bg-emerald-50 text-emerald-700 border border-emerald-200 font-bold">
                              WALK-IN
                            </span>
                          </div>
                          <div className="text-xs text-neutral-500">
                            Thu tiền trực tiếp tại quầy (Không qua Folio)
                          </div>
                        </>
                      ) : (
                        <>
                          <div className="font-semibold text-neutral-800 flex items-center gap-1.5">
                            <span>{order.roomNumber ? `Phòng ${order.roomNumber}` : 'Phòng dịch vụ'}</span>
                            <span className="px-1.5 py-0.5 text-[10px] rounded bg-neutral-100 text-neutral-700 border border-neutral-200 font-bold">
                              {order.paymentMethod || 'POST_TO_ROOM'}
                            </span>
                          </div>
                          <div className="text-xs text-neutral-500">
                            {order.bookingNumber ? `Booking #${order.bookingNumber}` : `Mã đơn: #${order.orderNumber}`}
                          </div>
                        </>
                      )}
                    </td>
                    <td className="py-3 px-4">
                      <div className="text-xs text-neutral-700 space-y-0.5">
                        {order.details.map((d) => (
                          <div key={d.id} className="truncate max-w-[200px]">
                            • {d.quantity}x {d.itemName}
                          </div>
                        ))}
                      </div>
                    </td>
                    <td className="py-3 px-4">
                      <div className="font-bold text-neutral-900 tabular-nums">{formatVND(order.totalAmount)}</div>
                      <div className="mt-0.5 flex items-center gap-1.5 text-[11px]">
                        <span className="font-semibold text-neutral-600">{order.paymentMethod}</span>
                        <span
                          className={`px-1.5 py-0.2 rounded font-bold ${
                            order.paymentStatus === 'PAID'
                              ? 'bg-emerald-50 text-emerald-700'
                              : 'bg-amber-50 text-amber-700'
                          }`}
                        >
                          {order.paymentStatus}
                        </span>
                      </div>
                    </td>
                    <td className="py-3 px-4">
                      <span
                        className={`inline-block px-2.5 py-0.5 rounded-full text-xs font-bold ${order.status === 'PENDING'
                          ? 'bg-amber-50 text-amber-700 border border-amber-200'
                          : order.status === 'PREPARING'
                            ? 'bg-blue-50 text-blue-700 border border-blue-200'
                            : order.status === 'DELIVERED'
                              ? 'bg-purple-50 text-purple-700 border border-purple-200'
                              : order.status === 'COMPLETED'
                                ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                                : 'bg-rose-50 text-rose-700 border border-rose-200'
                          }`}
                      >
                        {order.status === 'PENDING' && 'Chờ tiếp nhận'}
                        {order.status === 'PREPARING' && 'Đang chuẩn bị'}
                        {order.status === 'DELIVERED' && 'Đang giao phòng'}
                        {order.status === 'COMPLETED' && 'Hoàn thành'}
                        {order.status === 'CANCELLED' && 'Đã hủy'}
                      </span>
                    </td>
                    <td className="py-3 px-4 text-right">
                      {order.status !== 'CANCELLED' && order.status !== 'COMPLETED' && (
                        <div className="flex justify-end gap-1.5">
                          {order.status === 'PENDING' && (
                            <button
                              onClick={() => handleUpdateOrderStatus(order.id, 'PREPARING')}
                              className="px-2 py-1 bg-blue-50 text-blue-700 hover:bg-blue-100 rounded text-xs font-semibold"
                            >
                              Chuẩn bị
                            </button>
                          )}
                          {order.status === 'PREPARING' && (
                            <button
                              onClick={() => handleUpdateOrderStatus(order.id, 'DELIVERED')}
                              className="px-2 py-1 bg-purple-50 text-purple-700 hover:bg-purple-100 rounded text-xs font-semibold"
                            >
                              Giao phòng
                            </button>
                          )}
                          {order.status === 'DELIVERED' && (
                            <button
                              onClick={() => handleUpdateOrderStatus(order.id, 'COMPLETED')}
                              className="px-2 py-1 bg-emerald-50 text-emerald-700 hover:bg-emerald-100 rounded text-xs font-semibold"
                            >
                              Xong
                            </button>
                          )}
                          <button
                            onClick={() => setOrderToCancel(order)}
                            className="px-2 py-1 bg-rose-50 text-rose-700 hover:bg-rose-100 rounded text-xs font-semibold cursor-pointer"
                          >
                            Hủy
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Modal xác nhận đặt đơn và hạch toán Folio */}
      <Modal
        isOpen={isConfirmOrderModalOpen}
        onClose={() => setIsConfirmOrderModalOpen(false)}
        title={
          orderMode === 'CONTRACT'
            ? 'Xác nhận Đơn Tiệc / Hội nghị Đoàn'
            : orderMode === 'WALK_IN'
              ? 'Xác nhận Đơn Bán Lẻ Tại Quầy (WALK-IN)'
              : 'Xác nhận đặt đơn dịch vụ phòng'
        }
        description={
          orderMode === 'CONTRACT'
            ? 'Kiểm tra chi tiết đơn tiệc đoàn trước khi hạch toán vào Master Folio.'
            : orderMode === 'WALK_IN' || paymentMethod === 'CASH'
              ? 'Thanh toán tiền mặt trực tiếp tại quầy (CASH · PAID), ghi nhận dòng tiền và tách bạch hoàn toàn khỏi Folio phòng.'
              : 'Vui lòng kiểm tra lại thông tin đơn hàng trước khi tự động hạch toán vào hóa đơn Folio.'
        }
        maxWidth="xl"
      >
        <div className="space-y-4">
          {orderMode === 'CONTRACT' ? (
            <div className="p-3.5 bg-red-50/50 rounded-xl border border-red-200 grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Hợp đồng đoàn</div>
                <div className="mt-1 font-bold text-neutral-900 font-mono truncate">{selectedContract?.contractNumber || 'N/A'}</div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Tên đoàn</div>
                <div className="mt-1 font-semibold text-neutral-900 truncate">{selectedContract?.groupName || 'N/A'}</div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Hạch toán</div>
                <div className="mt-1">
                  <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-white border border-red-200 font-bold text-red-700">
                    {paymentMethod}
                  </span>
                </div>
              </div>
            </div>
          ) : orderMode === 'WALK_IN' ? (
            <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200 grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Loại đơn</div>
                <div className="mt-1 font-semibold text-neutral-900">Khách vãng lai / Bán lẻ</div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Khách sạn</div>
                <div className="mt-1 font-semibold text-neutral-900 truncate">{activeHotel?.name || 'N/A'}</div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Thanh toán</div>
                <div className="mt-1">
                  <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-emerald-50 border border-emerald-200 font-bold text-emerald-700">
                    CASH · PAID
                  </span>
                </div>
              </div>
            </div>
          ) : (
            <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200 grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Phòng nhận dịch vụ</div>
                <div className="mt-1 font-semibold text-neutral-900">
                  {selectedRoom ? `Phòng ${selectedRoom.roomNumber}` : 'Phòng đã chọn'}
                </div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Mã đơn đặt phòng</div>
                <div className="mt-1 font-bold text-neutral-900 font-mono truncate">
                  {selectedRoom?.bookingNumber || 'N/A'}
                </div>
              </div>
              <div>
                <div className="text-[11px] font-medium text-neutral-500 uppercase tracking-wider">Hạch toán</div>
                <div className="mt-1">
                  <span
                    className={`inline-flex items-center px-2 py-0.5 rounded-md border font-bold ${
                      paymentMethod === 'CASH'
                        ? 'bg-emerald-50 border-emerald-200 text-emerald-700'
                        : 'bg-red-50 border-red-200 text-red-700'
                    }`}
                  >
                    {paymentMethod === 'CASH' ? 'CASH · PAID' : paymentMethod}
                  </span>
                </div>
              </div>
            </div>
          )}

          <div className="max-h-60 overflow-y-auto divide-y divide-neutral-100 border border-neutral-200 rounded-xl bg-white">
            {cart.map(({ item, quantity }) => (
              <div key={item.id} className="p-3.5 flex justify-between items-center gap-4 text-sm">
                <div className="min-w-0">
                  <div className="font-semibold text-neutral-900 truncate">{item.name}</div>
                  <div className="text-xs text-neutral-500 mt-0.5 tabular-nums">
                    {formatVND(item.basePrice)} × {quantity}
                    {item.vatRate != null ? ` · VAT ${item.vatRate}%` : ''}
                  </div>
                </div>
                <div className="font-bold text-neutral-900 tabular-nums shrink-0">
                  {formatVND(item.basePrice * quantity)}
                </div>
              </div>
            ))}
          </div>

          <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200/80 space-y-2 text-xs">
            <div className="flex justify-between text-neutral-600">
              <span>Tiền hàng gốc:</span>
              <span className="tabular-nums font-medium">{formatVND(subTotal)}</span>
            </div>
            <div className="flex justify-between text-neutral-600">
              <span>Phí dịch vụ khách sạn (5%):</span>
              <span className="tabular-nums font-medium">{formatVND(serviceFeeAmount)}</span>
            </div>
            <div className="flex justify-between text-neutral-600">
              <span>{vatRateLabel}</span>
              <span className="tabular-nums font-medium">{formatVND(vatAmount)}</span>
            </div>
            <div className="flex justify-between items-baseline font-bold text-neutral-900 text-sm pt-2.5 border-t border-neutral-200">
              <span>
                {orderMode === 'CONTRACT' && paymentMethod === 'POST_TO_MASTER'
                  ? 'Tổng ghi nợ Master Folio:'
                  : orderMode === 'WALK_IN' || paymentMethod === 'CASH'
                    ? 'Tổng thanh toán tại quầy:'
                    : 'Tổng hạch toán Folio:'}
              </span>
              <span className="text-red-600 text-base font-extrabold tabular-nums">{formatVND(grandTotal)}</span>
            </div>
          </div>

          <div className="p-3.5 bg-amber-50 border border-amber-200 rounded-xl text-amber-900 text-xs flex items-start gap-2.5 leading-relaxed">
            <AlertCircle className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" />
            <span>
              <strong>Lưu ý tài chính:</strong> Thao tác này sẽ tự động trừ tồn kho mặt hàng và{' '}
              {orderMode === 'WALK_IN' || paymentMethod === 'CASH'
                ? <>ghi nhận phiếu thu tiền mặt <strong>{formatVND(grandTotal)}</strong> vào sổ dòng tiền (payments &amp; transactions), không ghi nợ vào Folio phòng.</>
                : orderMode === 'CONTRACT'
                  ? <>ghi nợ trực tiếp khoản phí <strong>{formatVND(grandTotal)}</strong> vào Master Folio hợp đồng đoàn.</>
                  : <>ghi nhận trực tiếp khoản phí <strong>{formatVND(grandTotal)}</strong> vào Sub-Folio của phòng.</>}
            </span>
          </div>

          <div className="flex flex-col-reverse sm:flex-row sm:items-center sm:justify-end gap-2.5 pt-4 border-t border-neutral-200">
            <Button
              variant="secondary"
              size="md"
              className="w-full sm:w-auto sm:min-w-[112px]"
              onClick={() => setIsConfirmOrderModalOpen(false)}
              disabled={isPlacingOrder}
            >
              Hủy bỏ
            </Button>
            <Button
              variant="primary"
              size="md"
              className="w-full sm:w-auto sm:min-w-[190px] font-semibold"
              onClick={handleConfirmPlaceOrder}
              isLoading={isPlacingOrder}
              leftIcon={<Send className="w-4 h-4" />}
            >
              Xác nhận Đơn Hàng
            </Button>
          </div>
        </div>
      </Modal>

      {/* Modal xác nhận hủy đơn dịch vụ */}
      <ConfirmModal
        isOpen={orderToCancel !== null}
        onClose={() => setOrderToCancel(null)}
        onConfirm={handleConfirmCancelOrder}
        title="Xác nhận hủy đơn dịch vụ"
        description={
          orderToCancel?.paymentMethod === 'CASH' || orderToCancel?.referenceType === 'WALK_IN'
            ? `Bạn có chắc chắn muốn hủy đơn hàng #${orderToCancel?.orderNumber}? Hệ thống sẽ hoàn trả tồn kho và mở yêu cầu hoàn tiền (Payment REFUND PENDING) chờ Kế toán phê duyệt, không ghi tác động vào Folio phòng.`
            : `Bạn có chắc chắn muốn hủy đơn hàng #${orderToCancel?.orderNumber}? Hệ thống sẽ hoàn trả số lượng tồn kho (đối với hàng hóa) và tự động tạo bút toán bù âm trên Folio để đối trừ cho khách.`
        }
        confirmText="Xác nhận hủy đơn"
        cancelText="Đóng"
        isLoading={isCancellingOrder}
        variant="danger"
      />
    </div>
  );
};
