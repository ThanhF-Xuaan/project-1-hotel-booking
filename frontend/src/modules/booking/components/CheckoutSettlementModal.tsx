import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  DollarSign,
  CreditCard,
  CheckCircle,
  AlertCircle,
  User,
  Phone,
  DoorOpen,
  Receipt,
  FileCheck,
  ShieldCheck,
  ExternalLink,
  Copy,
  Check,
  Loader2,
} from 'lucide-react';
import Modal from '../../../core/components/ui/Modal';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import Select from '../../../core/components/ui/Select';
import bookingService from '../services/booking.service';
import { financeService } from '../../finance/services/finance.service';
import { VNPAY_ATM_TEST_CARD } from '../../finance/utils/vnpay.utils';
import { getApiErrorMessage } from '../../../core/api/error';
import type { CheckoutSettlementResponse, SettlementLineItemDto } from '../types/booking.types';
import type { PaymentMethod } from '../../finance/types/finance.types';

export interface CheckoutSettlementModalProps {
  isOpen: boolean;
  onClose: () => void;
  bookingRoomId: number | null;
  onCheckOutSuccess: (bookingNumber: string) => void;
}

export const CheckoutSettlementModal: React.FC<CheckoutSettlementModalProps> = ({
  isOpen,
  onClose,
  bookingRoomId,
  onCheckOutSuccess,
}) => {
  const [settlement, setSettlement] = useState<CheckoutSettlementResponse | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [isProcessingCheckout, setIsProcessingCheckout] = useState(false);

  // Form thanh toán ngay
  const [paymentAmount, setPaymentAmount] = useState<number>(0);
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('CASH');
  const [paymentReference, setPaymentReference] = useState('');
  const [isSubmittingPayment, setIsSubmittingPayment] = useState(false);
  const [paymentError, setPaymentError] = useState<string | null>(null);
  const [blockingPendingIds, setBlockingPendingIds] = useState<number[]>([]);
  const [isCancellingSession, setIsCancellingSession] = useState(false);
  const [paymentSuccessMsg, setPaymentSuccessMsg] = useState<string | null>(null);

  // VNPay Sandbox Waiting & Sync State
  const [isWaitingVnPay, setIsWaitingVnPay] = useState(false);
  const [vnpayPaymentId, setVnpayPaymentId] = useState<number | null>(null);
  const [vnpayPaymentUrl, setVnpayPaymentUrl] = useState<string | null>(null);
  const [vnpayCopiedField, setVnpayCopiedField] = useState<string | null>(null);

  const vnpayPollRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const vnpayChannelRef = useRef<BroadcastChannel | null>(null);

  // Dọn dẹp listener & timer khi unmount
  useEffect(() => {
    return () => {
      if (vnpayPollRef.current) {
        clearInterval(vnpayPollRef.current);
        vnpayPollRef.current = null;
      }
      if (vnpayChannelRef.current) {
        vnpayChannelRef.current.close();
        vnpayChannelRef.current = null;
      }
    };
  }, []);

  const handleModalClose = useCallback(() => {
    setIsWaitingVnPay(false);
    setVnpayPaymentId(null);
    setVnpayPaymentUrl(null);
    if (vnpayPollRef.current) {
      clearInterval(vnpayPollRef.current);
      vnpayPollRef.current = null;
    }
    if (vnpayChannelRef.current) {
      vnpayChannelRef.current.close();
      vnpayChannelRef.current = null;
    }
    onClose();
  }, [onClose]);

  useEffect(() => {
    const handlePageShow = (event: PageTransitionEvent) => {
      if (event.persisted) {
        setIsSubmittingPayment(false);
        if (isOpen && bookingRoomId) {
          void bookingService.getCheckoutSettlement(bookingRoomId).then((res) => {
            if (res.result) setSettlement(res.result);
          });
        }
      }
    };
    window.addEventListener('pageshow', handlePageShow);
    return () => {
      window.removeEventListener('pageshow', handlePageShow);
    };
  }, [isOpen, bookingRoomId]);

  const fetchSettlement = useCallback(async () => {
    if (!bookingRoomId) return;
    setIsLoading(true);
    setPaymentError(null);
    try {
      const res = await bookingService.getCheckoutSettlement(bookingRoomId);
      if (res.result) {
        setSettlement(res.result);
        setPaymentAmount(res.result.balanceDue > 0 ? res.result.balanceDue : 0);
      }
    } catch (err: unknown) {
      console.error('Lỗi lấy thông tin quyết toán check-out:', err);
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể tải thông tin quyết toán check-out. Vui lòng thử lại.';
      setPaymentError(msg);
    } finally {
      setIsLoading(false);
    }
  }, [bookingRoomId]);

  useEffect(() => {
    const timer = setTimeout(() => {
      if (isOpen && bookingRoomId) {
        void fetchSettlement();
        setPaymentSuccessMsg(null);
      } else {
        setSettlement(null);
      }
    }, 0);
    return () => clearTimeout(timer);
  }, [isOpen, bookingRoomId, fetchSettlement]);

  const formatVND = (val?: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(val || 0);

  const handleCopyVnPayField = (field: string, text: string) => {
    void navigator.clipboard.writeText(text);
    setVnpayCopiedField(field);
    setTimeout(() => setVnpayCopiedField(null), 2000);
  };

  const handleVnPayPaymentSuccess = useCallback(async () => {
    if (vnpayPollRef.current) {
      clearInterval(vnpayPollRef.current);
      vnpayPollRef.current = null;
    }
    if (vnpayChannelRef.current) {
      vnpayChannelRef.current.close();
      vnpayChannelRef.current = null;
    }
    try {
      localStorage.removeItem('vnpay_payment_sync_event');
    } catch {
      void 0;
    }

    setIsWaitingVnPay(false);
    setPaymentSuccessMsg('Thanh toán qua cổng VNPay Sandbox thành công! Số dư nợ đã được tất toán.');
    await fetchSettlement();
  }, [fetchSettlement]);

  const startVnPaySync = useCallback((paymentId: number) => {
    if (vnpayPollRef.current) clearInterval(vnpayPollRef.current);
    if (vnpayChannelRef.current) vnpayChannelRef.current.close();

    // 1. BroadcastChannel đồng bộ liên tab
    try {
      const bc = new BroadcastChannel('vnpay_payment_sync');
      vnpayChannelRef.current = bc;
      bc.onmessage = (event) => {
        if (
          event.data?.type === 'VNPAY_PAYMENT_COMPLETED' &&
          (event.data.status === 'PAID' || event.data.status === 'SUCCESS') &&
          (!event.data.paymentId || event.data.paymentId === paymentId)
        ) {
          void handleVnPayPaymentSuccess();
        }
      };
    } catch (e) {
      console.warn('BroadcastChannel error:', e);
    }

    // 2. Window message listener
    const handleWindowMessage = (event: MessageEvent) => {
      if (
        event.data?.type === 'VNPAY_PAYMENT_COMPLETED' &&
        (event.data.status === 'PAID' || event.data.status === 'SUCCESS') &&
        (!event.data.paymentId || event.data.paymentId === paymentId)
      ) {
        window.removeEventListener('message', handleWindowMessage);
        void handleVnPayPaymentSuccess();
      }
    };
    window.addEventListener('message', handleWindowMessage);

    // 3. Polling dự phòng mỗi 2 giây
    vnpayPollRef.current = setInterval(async () => {
      try {
        const pRes = await financeService.getPaymentById(paymentId);
        if (pRes.result && pRes.result.status === 'SUCCESS') {
          window.removeEventListener('message', handleWindowMessage);
          void handleVnPayPaymentSuccess();
        } else if (
          pRes.result &&
          (pRes.result.status === 'FAILED' || pRes.result.status === 'CANCELLED')
        ) {
          if (vnpayPollRef.current) clearInterval(vnpayPollRef.current);
          window.removeEventListener('message', handleWindowMessage);
          setIsWaitingVnPay(false);
          setPaymentError('Giao dịch VNPay đã bị hủy hoặc thất bại.');
        }
      } catch {
        // network retry
      }
    }, 2000);
  }, [handleVnPayPaymentSuccess]);

  const handleCancelVnPayWaiting = () => {
    if (vnpayPollRef.current) {
      clearInterval(vnpayPollRef.current);
      vnpayPollRef.current = null;
    }
    if (vnpayChannelRef.current) {
      vnpayChannelRef.current.close();
      vnpayChannelRef.current = null;
    }
    setIsWaitingVnPay(false);
  };

  const handleMakePayment = async () => {
    if (!settlement) return;
    if (paymentAmount <= 0) {
      setPaymentError('Số tiền thanh toán phải lớn hơn 0 đ');
      return;
    }
    setIsSubmittingPayment(true);
    setPaymentError(null);
    setBlockingPendingIds([]);
    setPaymentSuccessMsg(null);
    try {
      if (paymentMethod === 'VNPAY') {
        const res = await financeService.createVnPayPayment({
          bookingId: settlement.bookingId,
          method: 'VNPAY',
          bankCode: 'NCB',
          amount: paymentAmount,
        });
        if (res.result?.paymentUrl) {
          const pId = res.result.paymentId;
          const pUrl = res.result.paymentUrl;
          setVnpayPaymentId(pId);
          setVnpayPaymentUrl(pUrl);
          setIsWaitingVnPay(true);
          try {
            const sess = {
              bookingId: settlement.bookingId,
              paymentId: pId,
              returnUrl: window.location.href,
              source: 'CHECKOUT_SETTLEMENT',
              time: Date.now(),
            };
            localStorage.setItem('vnpay_active_session', JSON.stringify(sess));
            localStorage.setItem(`vnpay_session_${pId}`, JSON.stringify(sess));
          } catch {
            void 0;
          }

          window.open(pUrl, '_blank');
          startVnPaySync(pId);
          return;
        }
        throw new Error('Không nhận được liên kết chuyển hướng VNPay Sandbox.');
      }

      await financeService.createPayment({
        bookingId: settlement.bookingId,
        totalAmount: paymentAmount,
        paymentMethod: paymentMethod,
        paymentPurpose: paymentAmount >= settlement.balanceDue ? 'FULL_PAYMENT' : 'DEPOSIT',
        transactionReference: paymentReference.trim() || undefined,
      });

      setPaymentSuccessMsg(`Ghi nhận thanh toán ${formatVND(paymentAmount)} thành công!`);
      setPaymentReference('');
      // Reload settlement data
      await fetchSettlement();
    } catch (err: unknown) {
      console.error('Lỗi ghi nhận thanh toán:', err);
      const apiErr = getApiErrorMessage(err, 'Ghi nhận thanh toán thất bại. Vui lòng kiểm tra lại.');
      setPaymentError(apiErr.code ? `[Mã ${apiErr.code}] ${apiErr.message}` : apiErr.message);

      if (apiErr.code === 8005) {
        try {
          const listRes = await financeService.getPaymentsByBookingId(settlement.bookingId);
          const staleIds = (listRes.result || [])
            .filter((p) => p.status === 'PENDING' && (p.paymentMethod === 'VNPAY' || p.paymentMethod === 'MOMO'))
            .sort((a, b) => b.id - a.id)
            .map((p) => p.id);
          setBlockingPendingIds(staleIds);
        } catch {
          // Bỏ qua nếu không tải được
        }
      }
    } finally {
      setIsSubmittingPayment(false);
    }
  };

  const handleCancelBlockingAndRetry = async () => {
    if (!settlement || blockingPendingIds.length === 0) return;
    setIsCancellingSession(true);
    try {
      for (const pid of blockingPendingIds) {
        try {
          await financeService.cancelPayment(pid);
        } catch {
          // Best-effort
        }
      }
      setBlockingPendingIds([]);
      setPaymentError(null);
      await handleMakePayment();
    } finally {
      setIsCancellingSession(false);
    }
  };

  const handleConfirmCheckOut = async () => {
    if (!bookingRoomId || !settlement) return;
    if (settlement.balanceDue > 0) {
      setPaymentError('Chưa thanh toán hết số dư còn nợ. Bắt buộc thanh toán 100% trước khi check-out!');
      return;
    }

    setIsProcessingCheckout(true);
    setPaymentError(null);
    try {
      await bookingService.checkOut(bookingRoomId);
      onCheckOutSuccess(settlement.bookingNumber);
      handleModalClose();
    } catch (err: unknown) {
      console.error('Lỗi khi xác nhận check-out:', err);
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Check-out thất bại. Vui lòng thử lại.';
      setPaymentError(msg);
    } finally {
      setIsProcessingCheckout(false);
    }
  };

  const getLineTypeBadge = (lineType: SettlementLineItemDto['lineType']) => {
    switch (lineType) {
      case 'ROOM_RATE':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-blue-50 text-blue-700 rounded-md">Tiền phòng</span>;
      case 'SURCHARGE':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-amber-50 text-amber-700 rounded-md">Phụ thu</span>;
      case 'PENALTY':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-red-50 text-red-700 rounded-md">Phạt phí</span>;
      case 'SERVICE':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-emerald-50 text-emerald-700 rounded-md">Dịch vụ phòng</span>;
      case 'PRODUCT':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-purple-50 text-purple-700 rounded-md">Sản phẩm/POS</span>;
      case 'FOOD_AND_BEVERAGE':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-orange-50 text-orange-700 rounded-md">Ẩm thực / F&amp;B</span>;
      case 'MINIBAR':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-teal-50 text-teal-700 rounded-md">Minibar</span>;
      case 'LAUNDRY':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-cyan-50 text-cyan-700 rounded-md">Giặt là</span>;
      case 'BANQUET':
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-rose-50 text-rose-700 rounded-md">Tiệc / Hội nghị</span>;
      default:
        return <span className="px-2 py-0.5 text-[11px] font-semibold bg-neutral-100 text-neutral-600 rounded-md">{lineType}</span>;
    }
  };

  const renderLineSettlementStatus = (item: SettlementLineItemDto) => {
    const status =
      item.settlementStatus || (item.paymentStatus === 'PAID' ? 'PAID' : 'UNPAID');
    const masterAmt = item.masterCoveredAmount ?? 0;
    const paidAmt = item.paidAmount ?? 0;
    const remainingAmt =
      item.remainingAmount ?? Math.max(0, (item.totalAmount || 0) - masterAmt - paidAmt);

    switch (status) {
      case 'MASTER':
        return (
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-blue-100 text-blue-800 whitespace-nowrap">
              ✓ Đã chuyển Master Folio ({formatVND(masterAmt > 0 ? masterAmt : item.totalAmount)})
            </span>
          </div>
        );
      case 'PARTIAL_MASTER':
        return (
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-indigo-100 text-indigo-800 whitespace-nowrap">
              ⇄ Chuyển 1 phần về Master
            </span>
            <span className="text-[10px] text-neutral-600 font-medium">
              Master: <strong className="text-indigo-700">{formatVND(masterAmt)}</strong> • Khách còn nợ:{' '}
              <strong className="text-red-600">{formatVND(remainingAmt)}</strong>
            </span>
          </div>
        );
      case 'PARTIAL_MASTER_PAID':
        return (
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-emerald-100 text-emerald-800 whitespace-nowrap">
              ✓ Đã tất toán (Master {formatVND(masterAmt)} • Khách {formatVND(paidAmt)})
            </span>
          </div>
        );
      case 'PAID':
        return (
          <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-emerald-100 text-emerald-800 whitespace-nowrap">
            ✓ Đã thanh toán
            {item.paymentMethod && item.paymentMethod !== 'POST_TO_ROOM'
              ? ` (${item.paymentMethod})`
              : ''}
          </span>
        );
      case 'PARTIAL_PAID':
        return (
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-cyan-100 text-cyan-800 whitespace-nowrap">
              ◐ TT 1 phần ({formatVND(paidAmt)})
            </span>
            <span className="text-[10px] text-amber-800 font-medium">
              Còn nợ: <strong>{formatVND(remainingAmt)}</strong>
            </span>
          </div>
        );
      case 'VOIDED':
        return (
          <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-neutral-200 text-neutral-600 line-through whitespace-nowrap">
            Đã hủy / hoàn
          </span>
        );
      default:
        return (
          <span className="inline-flex items-center px-2 py-0.5 rounded text-[10px] font-semibold bg-amber-100 text-amber-800 whitespace-nowrap">
            Ghi nợ phòng
          </span>
        );
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={handleModalClose}
      title="Quyết toán & Đóng sổ Check-out"
      description="Đối soát chi tiết chi phí phát sinh và thu khoản dư nợ trước khi hoàn tất trả phòng."
      maxWidth="4xl"
    >
      {isLoading ? (
        <div className="py-12 flex flex-col items-center justify-center space-y-3">
          <div className="w-8 h-8 border-3 border-red-600 border-t-transparent rounded-full animate-spin" />
          <p className="text-sm text-neutral-600 font-medium">Đang tập hợp bảng kê chi phí và số dư nợ...</p>
        </div>
      ) : !settlement ? (
        <div className="py-8 text-center text-neutral-500 text-sm">
          Không tìm thấy thông tin quyết toán của phòng đặt này.
        </div>
      ) : (
        <div className="space-y-4">
          {/* Guest & Room Quick Info Header */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 p-3.5 bg-neutral-50 rounded-xl border border-neutral-200 text-xs">
            <div className="min-w-0">
              <span className="text-neutral-500 flex items-center gap-1">
                <Receipt className="w-3.5 h-3.5 text-neutral-400 shrink-0" /> Mã đơn:
              </span>
              <p className="font-bold text-neutral-900 mt-0.5 truncate">{settlement.bookingNumber}</p>
            </div>
            <div className="min-w-0">
              <span className="text-neutral-500 flex items-center gap-1">
                <DoorOpen className="w-3.5 h-3.5 text-neutral-400 shrink-0" /> Phòng:
              </span>
              <p className="font-bold text-neutral-900 mt-0.5 truncate" title={`${settlement.roomNumber} (${settlement.roomTypeName})`}>
                {settlement.roomNumber} ({settlement.roomTypeName})
              </p>
            </div>
            <div className="min-w-0">
              <span className="text-neutral-500 flex items-center gap-1">
                <User className="w-3.5 h-3.5 text-neutral-400 shrink-0" /> Khách lưu trú:
              </span>
              <p className="font-bold text-neutral-900 mt-0.5 truncate">{settlement.guestName}</p>
            </div>
            <div className="min-w-0">
              <span className="text-neutral-500 flex items-center gap-1">
                <Phone className="w-3.5 h-3.5 text-neutral-400 shrink-0" /> Điện thoại:
              </span>
              <p className="font-bold text-neutral-900 mt-0.5 truncate">{settlement.guestPhone || 'Chưa cập nhật'}</p>
            </div>
          </div>

          {/* Messages */}
          {paymentError && (
            <div className="p-3 bg-red-50 border border-red-200 rounded-xl space-y-2 text-xs text-red-800">
              <div className="flex items-start gap-2.5">
                <AlertCircle className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                <span>{paymentError}</span>
              </div>
              {blockingPendingIds.length > 0 && (
                <div className="flex justify-end">
                  <Button
                    size="sm"
                    variant="primary"
                    onClick={() => void handleCancelBlockingAndRetry()}
                    isLoading={isCancellingSession}
                    className="bg-red-600 hover:bg-red-700 text-white text-xs whitespace-nowrap"
                  >
                    Hủy phiên PENDING cũ ({blockingPendingIds.map((id) => `#${id}`).join(', ')}) &amp; Mở lại VNPay
                  </Button>
                </div>
              )}
            </div>
          )}
          {paymentSuccessMsg && (
            <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-xl flex items-start gap-2.5 text-xs text-emerald-800">
              <CheckCircle className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
              <span>{paymentSuccessMsg}</span>
            </div>
          )}

          {/* Financial Summary Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
              <p className="text-[11px] font-semibold text-neutral-500 uppercase tracking-wider">Tổng chi phí phát sinh</p>
              <p className="text-lg font-extrabold text-neutral-900 mt-1 tabular-nums">{formatVND(settlement.grandTotal)}</p>
              <p className="text-[11px] text-neutral-500 mt-0.5">
                {(settlement.noShowPenaltyAmount ?? 0) > 0
                  ? `Bao gồm phạt No-show: ${formatVND(settlement.noShowPenaltyAmount)}`
                  : 'Tiền phòng + Phụ thu + Dịch vụ'}
              </p>
            </div>
            <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
              <p className="text-[11px] font-semibold text-neutral-500 uppercase tracking-wider">
                {(settlement.masterCoveredAmount ?? 0) > 0 ? 'Đã trả / Chuyển Master' : 'Đã thanh toán'}
              </p>
              <p className="text-lg font-extrabold text-emerald-600 mt-1 tabular-nums">{formatVND(settlement.totalPaid)}</p>
              <p className="text-[11px] text-neutral-500 mt-0.5">
                {(settlement.masterCoveredAmount ?? 0) > 0
                  ? `Master chịu: ${formatVND(settlement.masterCoveredAmount)} • Khách trả: ${formatVND(
                      settlement.customerPaidAmount ?? 0
                    )} (${settlement.paymentHistory?.length ?? 0} GD)`
                  : (settlement.paymentHistory?.length ?? 0) > 0
                    ? `${settlement.paymentHistory.length} lần giao dịch`
                    : (settlement.totalPaid ?? 0) > 0
                      ? 'Đã cấn trừ cọc / Master Folio'
                      : 'Chưa phát sinh giao dịch'}
              </p>
            </div>
            <div
              className={`p-3.5 rounded-xl border ${
                settlement.balanceDue > 0 ? 'bg-amber-50/80 border-amber-300' : 'bg-emerald-50/80 border-emerald-300'
              }`}
            >
              <p className="text-[11px] font-semibold text-neutral-600 uppercase tracking-wider">Số dư còn nợ (Balance Due)</p>
              <p
                className={`text-lg font-extrabold mt-1 tabular-nums ${
                  settlement.balanceDue > 0 ? 'text-amber-800' : 'text-emerald-700'
                }`}
              >
                {formatVND(settlement.balanceDue)}
              </p>
              <p className={`text-[11px] mt-0.5 font-semibold ${settlement.balanceDue > 0 ? 'text-amber-800' : 'text-emerald-700'}`}>
                {settlement.balanceDue > 0 ? 'Cần thanh toán trước khi check-out' : 'Đã hoàn tất 100% công nợ'}
              </p>
            </div>
          </div>

          {/* Folio Netting Surplus Refund Alert */}
          {(settlement.netOverpaymentAmount ?? 0) > 0 && (
            <div className="p-3 bg-blue-50 border border-blue-200 rounded-xl flex items-start gap-2.5 text-xs text-blue-900">
              <CheckCircle className="w-4 h-4 text-blue-600 shrink-0 mt-0.5" />
              <div>
                <p className="font-semibold text-blue-800">
                  Dôi dư tiền cọc sau bù trừ chéo (Folio Netting Surplus):{' '}
                  <span className="font-bold text-blue-900">{formatVND(settlement.netOverpaymentAmount)}</span>
                </p>
                <p className="text-[11px] text-blue-700 mt-0.5">
                  Số tiền thanh toán lớn hơn chi phí lưu trú thực tế (do có phòng No-Show hoặc cọc dư). Hệ thống sẽ tự động tạo yêu cầu hoàn tiền (REFUND PENDING) khi tất cả các phòng hoàn tất check-out.
                </p>
              </div>
            </div>
          )}

          {/* Itemized Line Items Table */}
          <div className="border border-neutral-200 rounded-xl overflow-hidden text-xs">
            <div className="bg-neutral-100 px-3.5 py-2.5 font-semibold text-neutral-800 flex items-center justify-between border-b border-neutral-200">
              <span>Bảng kê chi tiết từng dòng chi phí ({settlement.lineItems?.length || 0})</span>
              <span className="text-[11px] font-normal text-neutral-500">Đã bao gồm phí DV &amp; VAT</span>
            </div>
            <div className="overflow-x-auto max-h-64 overflow-y-auto">
              <table className="w-full text-left border-collapse">
                <thead className="sticky top-0 z-10 bg-neutral-50 border-b border-neutral-200 text-neutral-600 font-semibold">
                  <tr>
                    <th className="py-2.5 px-3 w-32 whitespace-nowrap">Loại</th>
                    <th className="py-2.5 px-3 min-w-[220px]">Khoản mục</th>
                    <th className="py-2.5 px-2 w-12 text-center whitespace-nowrap">SL</th>
                    <th className="py-2.5 px-3 w-28 text-right whitespace-nowrap">Đơn giá</th>
                    <th className="py-2.5 px-3 w-32 text-right whitespace-nowrap">Thành tiền</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100 bg-white">
                  {settlement.lineItems && settlement.lineItems.length > 0 ? (
                    settlement.lineItems.map((item, idx) => {
                      const hasSplitRemaining =
                        item.remainingAmount !== undefined &&
                        item.remainingAmount !== null &&
                        item.remainingAmount > 0 &&
                        item.remainingAmount < (item.totalAmount || 0);
                      return (
                        <tr key={idx} className="hover:bg-neutral-50/70 transition-colors">
                          <td className="py-2.5 px-3 whitespace-nowrap align-top">{getLineTypeBadge(item.lineType)}</td>
                          <td className="py-2.5 px-3 align-top">
                            <div className="flex flex-col gap-1">
                              <span className="font-medium text-neutral-900">{item.description}</span>
                              <div>{renderLineSettlementStatus(item)}</div>
                            </div>
                          </td>
                          <td className="py-2.5 px-2 text-center text-neutral-600 tabular-nums align-top">{item.quantity}</td>
                          <td className="py-2.5 px-3 text-right text-neutral-600 tabular-nums whitespace-nowrap align-top">{formatVND(item.unitPrice)}</td>
                          <td className="py-2.5 px-3 text-right tabular-nums whitespace-nowrap align-top">
                            <div className="font-bold text-neutral-900">{formatVND(item.totalAmount)}</div>
                            {hasSplitRemaining && (
                              <div className="text-[10px] font-semibold text-red-600 mt-0.5">
                                Khách còn: {formatVND(item.remainingAmount)}
                              </div>
                            )}
                          </td>
                        </tr>
                      );
                    })
                  ) : (
                    <tr>
                      <td colSpan={5} className="py-5 text-center text-neutral-400">
                        Không có khoản chi phí nào ghi nhận
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>

          {/* Payment History Section (if any) */}
          {settlement.paymentHistory && settlement.paymentHistory.length > 0 && (
            <div className="border border-neutral-200 rounded-xl overflow-hidden text-xs">
              <div className="bg-neutral-100 px-3.5 py-2 font-semibold text-neutral-800 border-b border-neutral-200">
                Lịch sử thanh toán đã ghi nhận ({settlement.paymentHistory.length})
              </div>
              <div className="divide-y divide-neutral-100 max-h-36 overflow-y-auto bg-white">
                {settlement.paymentHistory.map((p, idx) => (
                  <div key={idx} className="px-3.5 py-2.5 flex items-center justify-between gap-3 text-xs hover:bg-neutral-50">
                    <div className="space-y-0.5 min-w-0">
                      <p className="font-semibold text-neutral-800 truncate">
                        {p.paymentMethod} • {p.paymentPurpose || 'THANH TOÁN'}
                      </p>
                      <p className="text-[11px] text-neutral-400 truncate">
                        Mã GD: {p.transactionReference || p.id} • {p.paidAt ? new Date(p.paidAt).toLocaleString('vi-VN') : 'Thành công'}
                      </p>
                    </div>
                    <span className="font-extrabold text-emerald-600 tabular-nums whitespace-nowrap shrink-0">{formatVND(p.totalAmount)}</span>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Inline Payment Box (If balanceDue > 0) */}
          {settlement.balanceDue > 0 ? (
            <div className="p-4 bg-amber-50/70 border border-amber-200 rounded-xl space-y-3.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <CreditCard className="w-4 h-4 text-amber-700" />
                  <h4 className="text-xs font-bold text-amber-900 uppercase tracking-wide">
                    Thu tiền thanh toán số dư còn nợ
                  </h4>
                </div>
                <span className="text-[11px] text-amber-800 font-medium">
                  Cần thu: <strong className="font-bold">{formatVND(settlement.balanceDue)}</strong>
                </span>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-12 gap-3 items-start">
                {/* Ô 1: Số tiền thanh toán */}
                <div className="flex flex-col md:col-span-4">
                  <div className="flex justify-between items-center mb-1.5 gap-2">
                    <label className="text-[11px] font-semibold text-neutral-700">
                      Số tiền (VNĐ) <span className="text-red-600">*</span>
                    </label>
                    <button
                      type="button"
                      onClick={() => setPaymentAmount(settlement.balanceDue)}
                      className="text-[10px] px-2 py-0.5 rounded-md bg-blue-50 text-blue-700 hover:bg-blue-100 font-semibold whitespace-nowrap cursor-pointer"
                    >
                      Chọn tất cả nợ
                    </button>
                  </div>
                  <Input
                    type="number"
                    min="1000"
                    max={settlement.balanceDue}
                    value={paymentAmount || ''}
                    onChange={(e) => setPaymentAmount(Number(e.target.value))}
                    placeholder="Nhập số tiền"
                    className="!h-10 !text-xs !rounded-xl tabular-nums"
                  />
                </div>

                {/* Ô 2: Phương thức thanh toán */}
                <div className="flex flex-col md:col-span-5">
                  <div className="flex justify-between items-center mb-1.5">
                    <label className="text-[11px] font-semibold text-neutral-700">
                      Phương thức thanh toán <span className="text-red-600">*</span>
                    </label>
                  </div>
                  <Select<PaymentMethod>
                    value={paymentMethod}
                    onChange={(val) => setPaymentMethod(val as PaymentMethod)}
                    options={[
                      { value: 'CASH', label: 'Tiền mặt tại quầy (CASH)' },
                      { value: 'CREDIT_CARD', label: 'Thẻ POS quầy (CREDIT_CARD)' },
                      { value: 'VNPAY', label: 'Cổng VNPAY Sandbox (Quét mã/ATM)' },
                    ]}
                    size="sm"
                    triggerClassName="!h-10 !text-xs !rounded-xl"
                  />
                </div>

                {/* Ô 3: Mã tham chiếu / Biên lai */}
                <div className="flex flex-col md:col-span-3">
                  <div className="flex justify-between items-center mb-1.5">
                    <label className="text-[11px] font-semibold text-neutral-700">
                      Mã tham chiếu / Biên lai
                    </label>
                  </div>
                  <Input
                    value={paymentReference}
                    onChange={(e) => setPaymentReference(e.target.value)}
                    placeholder="VD: POS-9988, PT-001..."
                    className="!h-10 !text-xs !rounded-xl"
                  />
                </div>
              </div>

              {/* Waiting Card cho VNPay Sandbox */}
              {isWaitingVnPay && (
                <div className="p-3.5 bg-blue-50 border border-blue-200 rounded-xl space-y-2.5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <Loader2 className="w-4 h-4 text-blue-600 animate-spin shrink-0" />
                      <span className="text-xs font-bold text-blue-900">
                        Đang chờ khách thanh toán trên cổng VNPay Sandbox{vnpayPaymentId ? ` (#${vnpayPaymentId})` : ''}...
                      </span>
                    </div>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={handleCancelVnPayWaiting}
                      className="text-xs text-neutral-600 border-neutral-300 hover:bg-neutral-100 !py-1 !px-2.5 whitespace-nowrap"
                    >
                      Hủy chờ / Chọn cách khác
                    </Button>
                  </div>
                  <p className="text-[11px] text-blue-700 leading-relaxed">
                    Hệ thống đã mở cổng VNPay Sandbox ở tab mới. Khi hoàn tất thanh toán trên tab đó, tab sẽ tự đóng và màn hình quyết toán tại đây sẽ tự động cập nhật số dư về 0 đ.
                  </p>

                  {/* Thông tin thẻ ATM Demo để test nhanh */}
                  <div className="p-2.5 bg-white/90 border border-blue-100 rounded-lg text-xs space-y-1.5">
                    <div className="flex items-center justify-between text-[11px] font-semibold text-neutral-700">
                      <span>Thông tin thẻ ATM Test (Ngân hàng NCB):</span>
                      {vnpayPaymentUrl && (
                        <a
                          href={vnpayPaymentUrl}
                          target="_blank"
                          rel="noreferrer"
                          className="text-blue-600 hover:underline flex items-center gap-1 font-normal whitespace-nowrap"
                        >
                          Mở lại tab VNPay <ExternalLink className="w-3 h-3" />
                        </a>
                      )}
                    </div>
                    <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 text-[11px]">
                      <div className="flex items-center justify-between bg-neutral-50 px-2 py-1 rounded border border-neutral-200">
                        <span className="text-neutral-500">Số thẻ:</span>
                        <button
                          type="button"
                          onClick={() => handleCopyVnPayField('card', VNPAY_ATM_TEST_CARD.cardNumber)}
                          className="font-mono font-bold text-neutral-800 hover:text-blue-600 flex items-center gap-1"
                          title="Bấm để sao chép"
                        >
                          {VNPAY_ATM_TEST_CARD.cardNumber}
                          {vnpayCopiedField === 'card' ? <Check className="w-3 h-3 text-emerald-600" /> : <Copy className="w-3 h-3 text-neutral-400" />}
                        </button>
                      </div>
                      <div className="flex items-center justify-between bg-neutral-50 px-2 py-1 rounded border border-neutral-200">
                        <span className="text-neutral-500">Tên:</span>
                        <button
                          type="button"
                          onClick={() => handleCopyVnPayField('name', VNPAY_ATM_TEST_CARD.cardHolder)}
                          className="font-mono font-bold text-neutral-800 hover:text-blue-600 flex items-center gap-1"
                          title="Bấm để sao chép"
                        >
                          {VNPAY_ATM_TEST_CARD.cardHolder}
                          {vnpayCopiedField === 'name' ? <Check className="w-3 h-3 text-emerald-600" /> : <Copy className="w-3 h-3 text-neutral-400" />}
                        </button>
                      </div>
                      <div className="flex items-center justify-between bg-neutral-50 px-2 py-1 rounded border border-neutral-200">
                        <span className="text-neutral-500">Ngày phát hành:</span>
                        <button
                          type="button"
                          onClick={() => handleCopyVnPayField('date', VNPAY_ATM_TEST_CARD.issueDate)}
                          className="font-mono font-bold text-neutral-800 hover:text-blue-600 flex items-center gap-1"
                          title="Bấm để sao chép"
                        >
                          {VNPAY_ATM_TEST_CARD.issueDate} (OTP: 123456)
                          {vnpayCopiedField === 'date' ? <Check className="w-3 h-3 text-emerald-600" /> : <Copy className="w-3 h-3 text-neutral-400" />}
                        </button>
                      </div>
                    </div>
                  </div>
                </div>
              )}

              <div className="flex justify-end pt-1">
                <Button
                  variant="primary"
                  size="sm"
                  onClick={handleMakePayment}
                  disabled={isSubmittingPayment || paymentAmount <= 0 || isWaitingVnPay}
                  className="bg-neutral-900 hover:bg-black text-white !h-10 !px-4 whitespace-nowrap"
                >
                  {paymentMethod === 'VNPAY' ? (
                    <>
                      <ExternalLink className="w-3.5 h-3.5 mr-1.5 shrink-0" />
                      {isSubmittingPayment ? 'Đang khởi tạo VNPay...' : `Mở Cổng VNPAY Sandbox (${formatVND(paymentAmount)})`}
                    </>
                  ) : (
                    <>
                      <DollarSign className="w-3.5 h-3.5 mr-1.5 shrink-0" />
                      {isSubmittingPayment ? 'Đang ghi nhận...' : `Ghi nhận thu tiền (${formatVND(paymentAmount)})`}
                    </>
                  )}
                </Button>
              </div>
            </div>
          ) : (
            <div className="p-3.5 bg-emerald-50 border border-emerald-200 rounded-xl flex items-center gap-2.5 text-xs text-emerald-800">
              <ShieldCheck className="w-5 h-5 text-emerald-600 shrink-0" />
              <div>
                <p className="font-bold">Đủ điều kiện Check-out và Đóng sổ</p>
                <p className="text-[11px] text-emerald-700">
                  Toàn bộ công nợ đã được tất toán (0 đ). Nhấn nút bên dưới để đóng sổ phòng sang trạng thái <strong>DIRTY</strong> (Chờ dọn dẹp) và quyết toán hóa đơn.
                </p>
              </div>
            </div>
          )}

          {/* Action Footer */}
          <div className="pt-3.5 border-t border-neutral-200 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="text-xs text-neutral-500 min-w-0 flex-1">
              {settlement.balanceDue > 0 ? (
                <span className="text-amber-700 font-semibold flex items-center gap-1.5">
                  <AlertCircle className="w-4 h-4 shrink-0" />
                  <span>Nút Check-out bị khóa do còn số dư nợ {formatVND(settlement.balanceDue)}</span>
                </span>
              ) : (
                <span className="text-emerald-700 font-semibold flex items-center gap-1.5">
                  <CheckCircle className="w-4 h-4 shrink-0" />
                  <span>Sẵn sàng hoàn tất thủ tục trả phòng</span>
                </span>
              )}
            </div>

            <div className="flex items-center gap-2.5 shrink-0 justify-end">
              <Button
                variant="outline"
                size="sm"
                onClick={handleModalClose}
                disabled={isProcessingCheckout}
                className="!h-10 !px-4 whitespace-nowrap shrink-0"
              >
                Đóng / Thoát
              </Button>

              <Button
                variant="primary"
                size="sm"
                onClick={handleConfirmCheckOut}
                disabled={settlement.balanceDue > 0 || isProcessingCheckout}
                className="bg-red-600 hover:bg-red-700 text-white font-bold !h-10 !px-4 whitespace-nowrap shrink-0"
              >
                <FileCheck className="w-4 h-4 mr-1.5 shrink-0" />
                {isProcessingCheckout ? 'Đang đóng sổ...' : 'Xác nhận Check-out & Đóng sổ'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </Modal>
  );
};

export default CheckoutSettlementModal;
