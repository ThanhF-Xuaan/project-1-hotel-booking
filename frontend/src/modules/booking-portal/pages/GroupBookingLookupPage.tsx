import React, { useState, useEffect, useCallback } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  Search,
  Building2,
  Calendar,
  CheckCircle2,
  AlertCircle,
  XCircle,
  ArrowLeft,
  Users,
  CreditCard,
  Clock,
  ExternalLink,
  Loader2,
  RotateCcw,
} from 'lucide-react';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import { getApiErrorMessage } from '../../../core/api/error';
import { groupBookingService } from '../../booking/services/groupBooking.service';
import { CancelGroupContractModal } from '../../booking/components/CancelGroupContractModal';
import type { GroupContractResponse } from '../../booking/types/groupBooking.types';

export const GroupBookingLookupPage: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const urlContractNumber = searchParams.get('contractNumber') || '';
  const urlTaxCode = searchParams.get('taxCode') || '';

  const [contractNumber, setContractNumber] = useState(urlContractNumber);
  const [taxCode, setTaxCode] = useState(urlTaxCode);
  const [contract, setContract] = useState<GroupContractResponse | null>(null);
  const [isSearching, setIsSearching] = useState(Boolean(urlContractNumber));
  const [searchError, setSearchError] = useState('');
  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);
  const [cancelSuccess, setCancelSuccess] = useState(false);

  // VNPAY Sandbox 50% Deposit Gateway State
  const [isCreatingPayment, setIsCreatingPayment] = useState(false);
  const [isPollingPayment, setIsPollingPayment] = useState(false);
  const [paymentError, setPaymentError] = useState<string | null>(null);
  const [paymentSuccess, setPaymentSuccess] = useState(false);

  useEffect(() => {
    if (!urlContractNumber) return;

    let active = true;

    const fetchInitialContract = async () => {
      try {
        const res = await groupBookingService.getPublicContractByNumber(
          urlContractNumber.trim(),
          urlTaxCode.trim() || undefined
        );

        if (!active) return;
        if (res && res.result) {
          setContract(res.result);
        } else {
          setSearchError('Không tìm thấy thông tin hợp đồng đoàn. Vui lòng kiểm tra lại mã hợp đồng.');
        }
      } catch (err: unknown) {
        if (!active) return;
        const errInfo = getApiErrorMessage(
          err,
          'Không tìm thấy thông tin hợp đồng đoàn hoặc mã số thuế xác thực không khớp.'
        );
        setSearchError(errInfo.message);
      } finally {
        if (active) {
          setIsSearching(false);
        }
      }
    };

    void fetchInitialContract();

    return () => {
      active = false;
    };
  }, [urlContractNumber, urlTaxCode]);

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanNumber = contractNumber.trim();
    const cleanTax = taxCode.trim();
    if (!cleanNumber) return;
    if (!cleanTax) {
      setSearchError('Vui lòng nhập Mã số thuế hoặc Số điện thoại doanh nghiệp để xác thực tra cứu hợp đồng.');
      return;
    }

    setIsSearching(true);
    setSearchError('');
    setContract(null);
    setCancelSuccess(false);

    try {
      const res = await groupBookingService.getPublicContractByNumber(
        cleanNumber,
        cleanTax
      );

      if (res && res.result) {
        setContract(res.result);
      } else {
        setSearchError('Không tìm thấy thông tin hợp đồng đoàn. Vui lòng kiểm tra lại.');
      }
    } catch (err: unknown) {
      const errInfo = getApiErrorMessage(
        err,
        'Không tìm thấy thông tin hợp đồng đoàn hoặc mã số thuế/SĐT xác thực không khớp.'
      );
      setSearchError(errInfo.message);
    } finally {
      setIsSearching(false);
    }
  };

  const formatVND = (amount?: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  const refreshContract = useCallback(async () => {
    if (!contractNumber.trim()) return;
    try {
      const res = await groupBookingService.getPublicContractByNumber(
        contractNumber.trim(),
        taxCode.trim() || undefined
      );
      if (res?.result) {
        setContract(res.result);
      }
    } catch (e) {
      console.warn('Lỗi khi làm mới hợp đồng:', e);
    }
  }, [contractNumber, taxCode]);

  // Lắng nghe sự kiện đồng bộ thanh toán qua BroadcastChannel / localStorage / window message
  useEffect(() => {
    if (!contract?.contractNumber) return;

    const handleSync = (status: string, cNum?: string) => {
      if (status === 'PAID' || status === 'SUCCESS') {
        if (!cNum || cNum === contract.contractNumber) {
          setIsPollingPayment(false);
          setPaymentSuccess(true);
          void refreshContract();
        }
      }
    };

    let bc: BroadcastChannel | null = null;
    try {
      bc = new BroadcastChannel('vnpay_payment_sync');
      bc.onmessage = (event) => {
        if (event.data?.type === 'VNPAY_PAYMENT_COMPLETED') {
          handleSync(event.data.status, event.data.contractNumber);
        }
      };
    } catch {
      /* ignore BroadcastChannel unavailable */
    }

    const onMessage = (event: MessageEvent) => {
      if (event.data?.type === 'VNPAY_PAYMENT_COMPLETED') {
        handleSync(event.data.status, event.data.contractNumber);
      }
    };
    window.addEventListener('message', onMessage);

    const onStorage = (event: StorageEvent) => {
      if (event.key === 'vnpay_payment_sync_event' && event.newValue) {
        try {
          const parsed = JSON.parse(event.newValue);
          handleSync(parsed.status, parsed.contractNumber);
        } catch {
          /* ignore malformed storage event */
        }
      }
    };
    window.addEventListener('storage', onStorage);

    return () => {
      if (bc) bc.close();
      window.removeEventListener('message', onMessage);
      window.removeEventListener('storage', onStorage);
    };
  }, [contract?.contractNumber, refreshContract]);

  // Polling backend API khi đang chờ khách thanh toán trên cổng VNPAY
  useEffect(() => {
    if (!isPollingPayment || !contract?.contractNumber) return;

    let active = true;
    const interval = setInterval(async () => {
      try {
        const res = await groupBookingService.getLatestPaymentStatus(contract.contractNumber, taxCode.trim());
        if (!active) return;
        if (res?.result && res.result.status === 'SUCCESS') {
          clearInterval(interval);
          setIsPollingPayment(false);
          setPaymentSuccess(true);
          void refreshContract();
        }
      } catch (e) {
        console.warn('Lỗi khi polling trạng thái cọc VNPAY:', e);
      }
    }, 3000);

    const timeout = setTimeout(() => {
      if (active) setIsPollingPayment(false);
    }, 10 * 60 * 1000);

    return () => {
      active = false;
      clearInterval(interval);
      clearTimeout(timeout);
    };
  }, [isPollingPayment, contract?.contractNumber, taxCode, refreshContract]);

  const remainingDeposit = contract
    ? Math.max(0, (contract.depositAmount || 0) - (contract.depositPaidAmount || 0))
    : 0;

  const needsDeposit =
    contract &&
    remainingDeposit > 0 &&
    contract.status !== 'CANCELLED' &&
    contract.status !== 'CANCELLED_NO_DEPOSIT' &&
    contract.status !== 'NO_SHOW' &&
    contract.status !== 'SETTLED' &&
    contract.status !== 'COMPLETED';

  const handleCreateVnPayPayment = async () => {
    if (!contract) return;
    setIsCreatingPayment(true);
    setPaymentError(null);
    try {
      const res = await groupBookingService.createPublicGroupVnPayPayment(
        contract.contractNumber,
        taxCode.trim() || undefined,
        remainingDeposit
      );
      if (res.result?.paymentUrl) {
        try {
          localStorage.setItem(
            'vnpay_active_session',
            JSON.stringify({
              source: 'GROUP_PORTAL',
              contractNumber: contract.contractNumber,
              contractId: contract.id,
              isGroupContract: true,
              paymentId: res.result.paymentId,
              returnUrl: window.location.pathname + window.location.search,
            })
          );
        } catch {
          /* ignore storage quota/security error */
        }

        window.open(res.result.paymentUrl, '_blank');
        setIsPollingPayment(true);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Không thể khởi tạo phiên thanh toán VNPAY Sandbox.';
      setPaymentError(msg);
    } finally {
      setIsCreatingPayment(false);
    }
  };

  const getStatusBadge = (status: string) => {
    switch (status) {
      case 'DRAFT':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-neutral-100 text-neutral-800">Nháp / Báo giá</span>;
      case 'TENTATIVE':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-amber-100 text-amber-800 border border-amber-200">Giữ chỗ 3 ngày (Chờ cọc 50%)</span>;
      case 'DEPOSIT_PAID':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-emerald-100 text-emerald-800 border border-emerald-200">Đã cọc 50% (DEFINITE)</span>;
      case 'ROOMING_LIST_ATTACHED':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-blue-100 text-blue-800 border border-blue-200">Đã nộp danh sách khách</span>;
      case 'IN_HOUSE':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-purple-100 text-purple-800 border border-purple-200">Đoàn đang lưu trú</span>;
      case 'SETTLED':
      case 'COMPLETED':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-green-100 text-green-800">Hoàn thành</span>;
      case 'NO_SHOW':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-neutral-800 text-white">Vắng mặt (No-Show)</span>;
      case 'CANCELLED_NO_DEPOSIT':
      case 'CANCELLED':
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-red-100 text-red-800 border border-red-200">Đã hủy</span>;
      default:
        return <span className="px-2.5 py-1 text-xs font-bold rounded-full bg-neutral-100 text-neutral-700">{status}</span>;
    }
  };

  const isCancellable =
    contract &&
    contract.status !== 'CANCELLED' &&
    contract.status !== 'CANCELLED_NO_DEPOSIT' &&
    contract.status !== 'NO_SHOW' &&
    contract.status !== 'IN_HOUSE' &&
    contract.status !== 'SETTLED' &&
    contract.status !== 'COMPLETED';

  return (
    <div className="max-w-4xl mx-auto px-4 py-8 space-y-6">
      <div className="flex items-center justify-between">
        <button
          onClick={() => navigate('/')}
          className="flex items-center gap-1.5 text-xs font-bold text-neutral-600 hover:text-neutral-900 transition-colors cursor-pointer"
        >
          <ArrowLeft className="w-4 h-4" /> Về trang chủ
        </button>
        <span className="text-xs font-bold uppercase tracking-wider text-red-600 bg-red-50 border border-red-200 px-3 py-1 rounded-full">
          Cổng Doanh Nghiệp B2B (Corporate GIT Portal)
        </span>
      </div>

      <div className="bg-white rounded-2xl shadow-sm border border-neutral-200 p-6 sm:p-8 space-y-6">
        <div className="text-center max-w-lg mx-auto space-y-2">
          <div className="w-12 h-12 bg-red-100 text-red-600 rounded-full flex items-center justify-center mx-auto shadow-xs">
            <Building2 className="w-6 h-6" />
          </div>
          <h1 className="text-2xl font-black text-neutral-900 tracking-tight">
            Tra Cứu Hợp Đồng Khách Đoàn
          </h1>
          <p className="text-xs text-neutral-500 leading-relaxed">
            Kiểm tra tiến độ thực hiện hợp đồng, xác nhận đặt cọc 50%, hạn chót Cut-off Date nộp Rooming List và quản lý hủy đoàn trực tuyến.
          </p>
        </div>

        {/* Search Form */}
        <form onSubmit={handleSearch} className="max-w-xl mx-auto space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <Input
                label="Mã hợp đồng đoàn *"
                placeholder="VD: GC-202611-001"
                value={contractNumber}
                onChange={(e) => setContractNumber(e.target.value)}
                required
                className="h-11 font-mono uppercase font-bold"
              />
            </div>
            <div>
              <Input
                label="Mã số thuế / SĐT liên hệ *"
                placeholder="VD: 0100109106 hoặc 02462556789"
                value={taxCode}
                onChange={(e) => setTaxCode(e.target.value)}
                required
                className="h-11"
              />
            </div>
          </div>

          <Button
            type="submit"
            isLoading={isSearching}
            className="w-full h-11 bg-red-600 hover:bg-red-700 text-white font-bold flex items-center justify-center gap-2 shadow-xs cursor-pointer"
          >
            <Search className="w-4 h-4" />
            Tra Cứu Tiến Độ Hợp Đồng
          </Button>
        </form>

        {/* Search Error */}
        {searchError && (
          <div className="p-4 bg-red-50 border border-red-200 rounded-xl max-w-xl mx-auto flex items-start gap-3 text-red-700 text-xs">
            <AlertCircle className="w-5 h-5 shrink-0 text-red-600 mt-0.5" />
            <div>
              <p className="font-bold text-sm">Không tìm thấy hợp đồng</p>
              <p className="mt-0.5">{searchError}</p>
            </div>
          </div>
        )}

        {/* Cancel Success Alert */}
        {cancelSuccess && (
          <div className="p-4 bg-emerald-50 border border-emerald-200 rounded-xl max-w-xl mx-auto flex items-start gap-3 text-emerald-800 text-xs">
            <CheckCircle2 className="w-5 h-5 shrink-0 text-emerald-600 mt-0.5" />
            <div>
              <p className="font-bold text-sm">Yêu cầu hủy hợp đồng đoàn đã được tiếp nhận</p>
              <p className="mt-0.5">
                Hệ thống đã giải phóng kho phòng và chuyển hồ sơ hoàn cọc (nếu có) tới Bộ phận Kế toán thẩm duyệt.
              </p>
            </div>
          </div>
        )}

        {/* Contract Result View */}
        {contract && (
          <div className="border-t border-neutral-200 pt-6 space-y-6 animate-in fade-in duration-200">
            {/* Header info */}
            <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 bg-neutral-50 p-5 rounded-2xl border border-neutral-200">
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-mono text-lg font-black text-neutral-900">
                    {contract.contractNumber}
                  </span>
                  {getStatusBadge(contract.status)}
                </div>
                <div className="text-xs text-neutral-500 mt-1">
                  Đoàn: <strong className="text-neutral-800">{contract.groupName}</strong> ({contract.companyName || 'Doanh nghiệp'})
                </div>
                {contract.companyTaxCode && (
                  <div className="text-[11px] text-neutral-500">MST: {contract.companyTaxCode}</div>
                )}
              </div>

              {isCancellable && (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => setIsCancelModalOpen(true)}
                  className="border-red-300 text-red-700 hover:bg-red-50 text-xs font-bold"
                >
                  <XCircle className="w-4 h-4 mr-1.5 text-red-600" />
                  Yêu Cầu Hủy Hợp Đồng Đoàn
                </Button>
              )}
            </div>

            {/* Stay Period & Specs */}
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
              <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
                <span className="text-neutral-500 block mb-1">Ngày nhận phòng</span>
                <span className="font-bold text-neutral-900 flex items-center gap-1">
                  <Calendar className="w-3.5 h-3.5 text-red-600" /> {contract.checkInDate}
                </span>
              </div>
              <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
                <span className="text-neutral-500 block mb-1">Ngày trả phòng</span>
                <span className="font-bold text-neutral-900 flex items-center gap-1">
                  <Calendar className="w-3.5 h-3.5 text-neutral-500" /> {contract.checkOutDate}
                </span>
              </div>
              <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
                <span className="text-neutral-500 block mb-1">Quy mô đoàn</span>
                <span className="font-bold text-neutral-900 flex items-center gap-1">
                  <Users className="w-3.5 h-3.5 text-blue-600" /> {contract.totalRooms} phòng ({contract.totalGuests} khách)
                </span>
              </div>
              <div className="p-3.5 bg-neutral-50 rounded-xl border border-neutral-200">
                <span className="text-neutral-500 block mb-1">Hạn Cut-off Date</span>
                <span className="font-bold text-neutral-900 flex items-center gap-1">
                  <Clock className="w-3.5 h-3.5 text-amber-600" /> {contract.cutoffDate || 'N/A'}
                </span>
              </div>
            </div>

            {/* Financial Overview */}
            <div className="bg-neutral-50 rounded-2xl border border-neutral-200 p-5 space-y-3">
              <h3 className="text-xs font-bold uppercase tracking-wider text-neutral-600 flex items-center gap-2">
                <CreditCard className="w-4 h-4 text-red-600" />
                <span>Quyết Toán & Tiến Độ Đặt Cọc (Điều 328 BLDS 2015)</span>
              </h3>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-2 text-xs">
                <div className="p-3 bg-white rounded-xl border border-neutral-200">
                  <span className="text-neutral-500 block mb-0.5">Tổng giá trị hợp đồng</span>
                  <span className="font-black text-base text-neutral-900">{formatVND(contract.totalContractValue)}</span>
                </div>
                <div className="p-3 bg-white rounded-xl border border-neutral-200">
                  <span className="text-neutral-500 block mb-0.5">Tiền cọc quy định (50%)</span>
                  <span className="font-black text-base text-amber-700">{formatVND(contract.depositAmount)}</span>
                </div>
                <div className="p-3 bg-white rounded-xl border border-neutral-200">
                  <span className="text-neutral-500 block mb-0.5">Tiền cọc đã thanh toán</span>
                  <span className="font-black text-base text-emerald-700">{formatVND(contract.depositPaidAmount)}</span>
                </div>
              </div>
            </div>

            {/* VNPAY SANDBOX 50% DEPOSIT GATEWAY CARD */}
            {needsDeposit && (
              <div className="bg-gradient-to-br from-red-50 via-white to-amber-50 rounded-2xl border-2 border-red-200 p-6 space-y-5 shadow-sm">
                <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-3 border-b border-red-100 pb-4">
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-xl bg-red-600 text-white font-bold flex items-center justify-center text-sm shadow-xs">
                      VNP
                    </div>
                    <div>
                      <h3 className="text-base font-black text-neutral-900 tracking-tight flex items-center gap-2">
                        <span>Thanh Toán Đặt Cọc 50% Trực Tuyến Qua VNPAY Sandbox</span>
                        <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-red-100 text-red-700">
                          Điều 328 BLDS 2015
                        </span>
                      </h3>
                      <p className="text-xs text-neutral-600">
                        Xác nhận đặt cọc để kích hoạt Quỹ phòng Chắc chắn (DEFINITE) & Khởi tạo MasterFolio đoàn
                      </p>
                    </div>
                  </div>

                  <div className="text-right">
                    <span className="text-[11px] text-neutral-500 block">Số tiền cọc cần thanh toán:</span>
                    <span className="text-xl sm:text-2xl font-black text-red-600">
                      {formatVND(remainingDeposit)}
                    </span>
                  </div>
                </div>

                {/* Test Card NCB Sandbox Guide */}
                <div className="bg-white/80 backdrop-blur-xs border border-red-100 rounded-xl p-4 text-xs space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-neutral-800 flex items-center gap-1.5">
                      <CreditCard className="w-4 h-4 text-red-600" />
                      Thông tin Thẻ ATM kiểm thử VNPAY Sandbox (NCB Bank):
                    </span>
                    <span className="text-[11px] px-2 py-0.5 rounded bg-neutral-100 text-neutral-600 font-mono">
                      Môi trường Thử nghiệm
                    </span>
                  </div>
                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5 pt-1 text-[11px]">
                    <div className="bg-neutral-50 p-2 rounded-lg border border-neutral-200">
                      <span className="text-neutral-400 block text-[10px]">NGÂN HÀNG</span>
                      <strong className="text-neutral-900">NCB (Quốc Dân)</strong>
                    </div>
                    <div className="bg-neutral-50 p-2 rounded-lg border border-neutral-200">
                      <span className="text-neutral-400 block text-[10px]">SỐ THẺ TEST</span>
                      <strong className="text-neutral-900 font-mono">9704 1985 2619 1432 198</strong>
                    </div>
                    <div className="bg-neutral-50 p-2 rounded-lg border border-neutral-200">
                      <span className="text-neutral-400 block text-[10px]">TÊN CHỦ THẺ</span>
                      <strong className="text-neutral-900">NGUYEN VAN A</strong>
                    </div>
                    <div className="bg-neutral-50 p-2 rounded-lg border border-neutral-200">
                      <span className="text-neutral-400 block text-[10px]">NGÀY PH / OTP</span>
                      <strong className="text-neutral-900 font-mono">07/15 • OTP: 123456</strong>
                    </div>
                  </div>
                </div>

                {/* Error Banner */}
                {paymentError && (
                  <div className="p-3 bg-red-100/80 border border-red-300 text-red-800 text-xs rounded-xl flex items-center gap-2">
                    <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
                    <span>{paymentError}</span>
                  </div>
                )}

                {/* Polling Banner */}
                {isPollingPayment && (
                  <div className="p-3 bg-amber-50 border border-amber-200 text-amber-800 text-xs rounded-xl flex items-center justify-between gap-3">
                    <div className="flex items-center gap-2">
                      <Loader2 className="w-4 h-4 text-amber-600 animate-spin shrink-0" />
                      <span>
                        Cổng thanh toán VNPAY đã mở trong tab mới. Đang đối soát và chờ kết quả giao dịch...
                      </span>
                    </div>
                    <button
                      type="button"
                      onClick={() => void refreshContract()}
                      className="text-amber-900 font-bold hover:underline flex items-center gap-1 cursor-pointer text-xs"
                    >
                      <RotateCcw className="w-3.5 h-3.5" /> Kiểm tra lại
                    </button>
                  </div>
                )}

                {/* CTA Button */}
                <div className="flex flex-col sm:flex-row gap-3">
                  <Button
                    type="button"
                    isLoading={isCreatingPayment}
                    onClick={handleCreateVnPayPayment}
                    className="w-full sm:flex-1 h-12 bg-red-600 hover:bg-red-700 text-white font-bold text-sm rounded-xl flex items-center justify-center gap-2 shadow-sm cursor-pointer"
                  >
                    <ExternalLink className="w-4 h-4" />
                    Thanh Toán Cọc {formatVND(remainingDeposit)} Qua VNPAY Sandbox
                  </Button>
                </div>
              </div>
            )}

            {/* Payment Success Alert */}
            {paymentSuccess && (
              <div className="p-4 bg-emerald-50 border-2 border-emerald-300 rounded-2xl flex items-start gap-3 text-emerald-900 text-xs shadow-xs animate-in fade-in">
                <CheckCircle2 className="w-5 h-5 shrink-0 text-emerald-600 mt-0.5" />
                <div className="space-y-1">
                  <p className="font-bold text-sm">Xác nhận thanh toán cọc 50% thành công!</p>
                  <p className="text-emerald-700">
                    Giao dịch qua cổng VNPAY Sandbox đã được ghi nhận. Quỹ phòng (Room Blocks) của hợp đồng đoàn{' '}
                    <strong>{contract.contractNumber}</strong> đã được chuyển sang trạng thái <strong>DEFINITE (Chắc chắn)</strong>, và MasterFolio đoàn đã sẵn sàng cho giai đoạn nộp Rooming List.
                  </p>
                </div>
              </div>
            )}

            {/* Room Blocks List */}
            {contract.roomBlocks && contract.roomBlocks.length > 0 && (
              <div className="space-y-3">
                <h3 className="text-xs font-bold uppercase tracking-wider text-neutral-600">
                  Chi tiết cơ cấu Quỹ phòng (Room Blocks)
                </h3>
                <div className="overflow-x-auto border border-neutral-200 rounded-xl">
                  <table className="w-full text-xs text-left">
                    <thead className="bg-neutral-100 text-neutral-700 font-bold border-b border-neutral-200">
                      <tr>
                        <th className="p-3">Hạng phòng</th>
                        <th className="p-3 text-center">Số phòng khóa</th>
                        <th className="p-3 text-center">Đã xếp khách</th>
                        <th className="p-3 text-right">Đơn giá thỏa thuận / đêm</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-neutral-200">
                      {contract.roomBlocks.map((b) => (
                        <tr key={b.id} className="hover:bg-neutral-50">
                          <td className="p-3 font-medium text-neutral-900">{b.roomTypeName || `Hạng phòng #${b.hotelRoomTypeId}`}</td>
                          <td className="p-3 text-center font-bold text-red-600">{b.blockedRooms}</td>
                          <td className="p-3 text-center font-semibold text-neutral-700">{b.pickedUpRooms}</td>
                          <td className="p-3 text-right font-medium text-neutral-800">{formatVND(b.negotiatedRatePerNight)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </div>
        )}
      </div>

      {/* Cancel Modal */}
      {isCancelModalOpen && contract && (
        <CancelGroupContractModal
          isOpen={isCancelModalOpen}
          onClose={() => setIsCancelModalOpen(false)}
          target={{
            contractId: contract.id,
            contractNumber: contract.contractNumber,
            companyName: contract.companyName,
            isPublic: true,
            verificationCode: taxCode.trim(),
          }}
          onSuccess={(res) => {
            setContract(res);
            setCancelSuccess(true);
            setIsCancelModalOpen(false);
          }}
        />
      )}
    </div>
  );
};

export default GroupBookingLookupPage;
