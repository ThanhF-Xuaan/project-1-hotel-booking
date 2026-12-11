import React, { useState, useEffect, useCallback } from 'react';
import { createPortal } from 'react-dom';
import {
  X,
  Building2,
  Calendar,
  DollarSign,
  AlertTriangle,
  BedDouble,
  ShieldAlert,
  FileText,
  CreditCard,
  Ban,
  Receipt,
  Upload,
  ExternalLink,
  KeyRound,
  LogOut,
  UserX,
  AlertCircle,
} from 'lucide-react';
import type {
  GroupContractResponse,
  GroupRoomBlockResponse,
} from '../types/groupBooking.types';
import { groupBookingService } from '../services/groupBooking.service';
import { ConfirmModal } from '../../../core/components/ui/ConfirmModal';
import { ToastContainer, type ToastMessage } from '../../../core/components/ui/Toast';
import { MasterFolioModal } from '../../finance/components/MasterFolioModal';
import { RoomingListImportModal } from './RoomingListImportModal';
import { getUserRoles } from '../../auth/utils/token.utils';
import { CancelGroupContractModal } from './CancelGroupContractModal';
import { GroupCheckInModal } from './GroupCheckInModal';
import { GroupCheckOutModal } from './GroupCheckOutModal';

interface GroupDetailDrawerProps {
  contract: GroupContractResponse | null;
  isOpen: boolean;
  onClose: () => void;
  onRefresh: () => Promise<void>;
  onNotify?: (type: 'success' | 'error', message: string, title?: string) => void;
}

export const GroupDetailDrawer: React.FC<GroupDetailDrawerProps> = ({
  contract,
  isOpen,
  onClose,
  onRefresh,
  onNotify,
}) => {
  const [activeTab, setActiveTab] = useState<'INFO' | 'BLOCKS'>('INFO');
  const [roomBlocks, setRoomBlocks] = useState<GroupRoomBlockResponse[]>([]);
  const [isLoadingBlocks, setIsLoadingBlocks] = useState(false);

  // Deposit Form state
  const [depositAmount, setDepositAmount] = useState<string>('');
  const [transactionRef, setTransactionRef] = useState<string>('');
  const [depositNotes, setDepositNotes] = useState<string>('');
  const [isDepositing, setIsDepositing] = useState(false);
  const [depositError, setDepositError] = useState<string | null>(null);
  const [isCreatingVnPay, setIsCreatingVnPay] = useState(false);
  const [vnpayError, setVnpayError] = useState<string | null>(null);

  // Cancel form
  const [showTieredCancelModal, setShowTieredCancelModal] = useState(false);

  // No-Show form
  const [showNoShowModal, setShowNoShowModal] = useState(false);
  const [noShowReason, setNoShowReason] = useState('Đoàn không đến nhận phòng theo lịch hẹn');
  const [isSubmittingNoShow, setIsSubmittingNoShow] = useState(false);
  const [noShowError, setNoShowError] = useState<string | null>(null);

  // Cut-off Release confirm modal
  const [releaseBlockId, setReleaseBlockId] = useState<number | null>(null);
  const [isReleasing, setIsReleasing] = useState(false);
  const [releaseError, setReleaseError] = useState<string | null>(null);
  const [fallbackToasts, setFallbackToasts] = useState<ToastMessage[]>([]);

  const notify = useCallback(
    (type: 'success' | 'error', message: string, title?: string) => {
      if (onNotify) {
        onNotify(type, message, title);
        return;
      }
      setFallbackToasts((prev) => [...prev, { id: Date.now() + Math.random(), type, title, message }]);
    },
    [onNotify]
  );

  const dismissFallbackToast = useCallback((id: number) => {
    setFallbackToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);
  const [isMasterFolioOpen, setIsMasterFolioOpen] = useState(false);
  const [isRoomingListOpen, setIsRoomingListOpen] = useState(false);
  const [isGroupCheckInOpen, setIsGroupCheckInOpen] = useState(false);
  const [isGroupCheckOutOpen, setIsGroupCheckOutOpen] = useState(false);

  useEffect(() => {
    if (!isOpen || !contract?.id) return;
    let ignore = false;
    Promise.resolve().then(() => {
      if (!ignore) setIsLoadingBlocks(true);
    });
    groupBookingService
      .getRoomBlocks(contract.id)
      .then((res) => {
        if (!ignore) {
          setRoomBlocks(res.result || []);
        }
      })
      .catch((err: unknown) => {
        if (!ignore) {
          console.warn('Lỗi khi tải room blocks:', err);
        }
      })
      .finally(() => {
        if (!ignore) {
          setIsLoadingBlocks(false);
        }
      });

    if (contract.depositAmount && contract.depositPaidAmount < contract.depositAmount) {
      Promise.resolve().then(() => {
        if (!ignore) {
          setDepositAmount(String(contract.depositAmount - contract.depositPaidAmount));
        }
      });
    }

    return () => {
      ignore = true;
    };
  }, [isOpen, contract?.id, contract?.depositAmount, contract?.depositPaidAmount]);

  useEffect(() => {
    if (!isOpen || !contract?.contractNumber) return;

    const handleSync = (status: string, cNum?: string) => {
      if (status === 'PAID' || status === 'SUCCESS') {
        if (!cNum || cNum === contract.contractNumber) {
          void onRefresh();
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
    } catch { /* BroadcastChannel unavailable */ }

    const onMessage = (event: MessageEvent) => {
      if (event.data?.type === 'VNPAY_PAYMENT_COMPLETED') {
        handleSync(event.data.status, event.data.contractNumber);
      }
    };
    window.addEventListener('message', onMessage);

    return () => {
      if (bc) bc.close();
      window.removeEventListener('message', onMessage);
    };
  }, [isOpen, contract?.contractNumber, onRefresh]);

  if (!isOpen || !contract) return null;

  const depositPercent =
    contract.depositAmount > 0
      ? Math.min(100, Math.round((contract.depositPaidAmount / contract.depositAmount) * 100))
      : 0;

  const nowDate = new Date();
  const isDepositExpired = contract.depositDueDate
    ? new Date(contract.depositDueDate) < nowDate
    : false;
  const isCutoffPassed = contract.cutoffDate
    ? new Date(contract.cutoffDate) < nowDate
    : false;

  const handleCreateVnPayStaff = async () => {
    if (!contract?.id) return;
    setIsCreatingVnPay(true);
    setVnpayError(null);
    try {
      const amt = Number(depositAmount) || undefined;
      const res = await groupBookingService.createGroupVnPayPayment(contract.id, amt);
      if (res.result?.paymentUrl) {
        try {
          localStorage.setItem(
            'vnpay_active_session',
            JSON.stringify({
              source: 'WALK_IN',
              contractNumber: contract.contractNumber,
              contractId: contract.id,
              isGroupContract: true,
              paymentId: res.result.paymentId,
              returnUrl: window.location.pathname + window.location.search,
            })
          );
        } catch { /* localStorage unavailable */ }

        window.open(res.result.paymentUrl, '_blank');
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Không thể tạo phiên thanh toán VNPAY Sandbox.';
      setVnpayError(msg);
    } finally {
      setIsCreatingVnPay(false);
    }
  };

  const handleDepositSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setDepositError(null);
    const amt = Number(depositAmount);
    if (!amt || amt <= 0) {
      setDepositError('Vui lòng nhập số tiền cọc hợp lệ');
      return;
    }
    if (!transactionRef.trim()) {
      setDepositError('Vui lòng nhập mã giao dịch ngân hàng / số phiếu thu');
      return;
    }

    try {
      setIsDepositing(true);
      await groupBookingService.confirmDeposit(contract.id, {
        amount: amt,
        paymentMethodId: 1, // Bank Transfer
        transactionReference: transactionRef.trim(),
        notes: depositNotes.trim() || undefined,
      });
      notify(
        'success',
        'Hệ thống đã kích hoạt Room Block DEFINITE và tạo Master Folio.',
        'Xác nhận đặt cọc 50% thành công'
      );
      await onRefresh();
      setTransactionRef('');
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Lỗi khi xác nhận cọc';
      setDepositError(msg);
    } finally {
      setIsDepositing(false);
    }
  };

  const handleReleaseBlock = (blockId: number) => {
    setReleaseError(null);
    setReleaseBlockId(blockId);
  };

  const handleConfirmReleaseBlock = async () => {
    if (!releaseBlockId || !contract?.id) return;
    setReleaseError(null);
    try {
      setIsReleasing(true);
      await groupBookingService.releaseCutoff(contract.id, releaseBlockId);
      const updated = await groupBookingService.getRoomBlocks(contract.id);
      setRoomBlocks(updated.result || []);
      setReleaseBlockId(null);
      await onRefresh();
      notify(
        'success',
        'Các phòng chưa gán đã được giải phóng về lại quỹ phòng bán công khai.',
        'Giải phóng quỹ phòng thành công'
      );
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Lỗi khi giải phóng phòng';
      setReleaseError(msg);
      notify('error', msg, 'Không thể giải phóng phòng');
    } finally {
      setIsReleasing(false);
    }
  };

  const handleConfirmNoShow = async () => {
    if (!contract?.id) return;
    if (!noShowReason.trim()) {
      setNoShowError('Vui lòng nhập lý do ghi nhận No-Show trước khi xác nhận.');
      return;
    }
    setNoShowError(null);
    try {
      setIsSubmittingNoShow(true);
      await groupBookingService.markNoShow(contract.id, noShowReason.trim());
      setShowNoShowModal(false);
      await onRefresh();
      onClose();
      notify(
        'success',
        `Hợp đồng ${contract.contractNumber} đã thu 100% tiền cọc (Điều 328 BLDS 2015), giải phóng phòng và hủy hàng đợi tạm trú BCA.`,
        'Đã ghi nhận khách đoàn vắng mặt (No-Show)'
      );
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        'Lỗi khi đánh dấu No-Show khách đoàn';
      setNoShowError(msg);
      notify('error', msg, 'Không thể ghi nhận No-Show');
    } finally {
      setIsSubmittingNoShow(false);
    }
  };

  return createPortal(
    <div className="fixed inset-0 z-50 overflow-hidden bg-black/50 backdrop-blur-xs flex justify-end">
      <div className="w-full max-w-3xl bg-white h-full shadow-2xl flex flex-col animate-in slide-in-from-right duration-300">
        {/* Drawer Header */}
        <div className="p-6 bg-neutral-900 text-white flex items-center justify-between border-b border-neutral-800">
          <div>
            <div className="flex items-center gap-3">
              <span className="px-2.5 py-1 bg-red-600 text-white font-mono text-xs font-bold rounded-lg tracking-wider">
                {contract.contractNumber}
              </span>
              <span
                className={`px-2.5 py-1 text-xs font-bold rounded-lg uppercase whitespace-nowrap ${contract.status === 'DEPOSIT_PAID' || contract.status === 'ROOMING_LIST_ATTACHED'
                  ? 'bg-green-500/20 text-green-400 border border-green-500/30'
                  : contract.status === 'TENTATIVE'
                    ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30'
                    : contract.status === 'IN_HOUSE'
                      ? 'bg-blue-500/20 text-blue-400 border border-blue-500/30'
                      : contract.status === 'NO_SHOW'
                        ? 'bg-neutral-800 text-neutral-100 border border-neutral-600'
                        : contract.status === 'CANCELLED' || contract.status === 'CANCELLED_NO_DEPOSIT'
                          ? 'bg-red-500/20 text-red-300 border border-red-500/30'
                          : 'bg-neutral-700 text-neutral-300'
                  }`}
              >
                {contract.status === 'DEPOSIT_PAID'
                  ? 'Đã đặt cọc 50%'
                  : contract.status === 'TENTATIVE'
                    ? 'Giữ chỗ 3 ngày (Chờ cọc)'
                    : contract.status === 'ROOMING_LIST_ATTACHED'
                      ? 'Đã nộp danh sách'
                      : contract.status === 'IN_HOUSE'
                        ? 'Đang lưu trú'
                        : contract.status === 'NO_SHOW'
                          ? 'Vắng mặt (No-Show)'
                          : contract.status === 'SETTLED'
                            ? 'Đã quyết toán'
                            : contract.status === 'COMPLETED'
                              ? 'Hoàn thành'
                              : contract.status === 'CANCELLED_NO_DEPOSIT'
                                ? 'Hủy (Quá hạn cọc)'
                                : contract.status === 'CANCELLED'
                                  ? 'Đã hủy'
                                  : contract.status}
              </span>
            </div>
            <h2 className="text-xl font-black text-white mt-2 tracking-tight">
              {contract.groupName}
            </h2>
            <p className="text-xs text-neutral-400 mt-0.5">
              {contract.companyName || 'Khách đoàn tự do'} • MST: {contract.companyTaxCode} • Người ký: {contract.signerName || '---'}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-2 text-neutral-400 hover:text-white rounded-xl hover:bg-neutral-800 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Tab Controls */}
        <div className="flex items-center justify-between border-b border-neutral-200 bg-neutral-50 px-6 pt-3 text-xs font-bold uppercase tracking-wider">
          <div className="flex gap-6">
            <button
              type="button"
              onClick={() => setActiveTab('INFO')}
              className={`pb-3 border-b-2 transition-colors cursor-pointer flex items-center gap-2 ${activeTab === 'INFO'
                ? 'border-red-600 text-red-600'
                : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
            >
              <Building2 className="w-4 h-4" />
              Hợp Đồng & Quản Lý Cọc
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('BLOCKS')}
              className={`pb-3 border-b-2 transition-colors cursor-pointer flex items-center gap-2 ${activeTab === 'BLOCKS'
                ? 'border-red-600 text-red-600'
                : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
            >
              <BedDouble className="w-4 h-4" />
              Quỹ Phòng Đoàn ({roomBlocks.length})
            </button>
          </div>

          <div className="flex items-center gap-2 mb-2">
            <button
              type="button"
              onClick={() => setIsRoomingListOpen(true)}
              className="px-3 py-1.5 bg-blue-50 hover:bg-blue-100 text-blue-700 border border-blue-200 rounded-xl text-xs font-bold transition-all shadow-xs flex items-center gap-1.5 cursor-pointer"
            >
              <Upload className="w-3.5 h-3.5 text-blue-600" />
              Import Rooming List
            </button>
            <button
              type="button"
              onClick={() => setIsMasterFolioOpen(true)}
              className="px-3 py-1.5 bg-red-600 hover:bg-red-700 text-white rounded-xl text-xs font-bold transition-all shadow-xs flex items-center gap-1.5 cursor-pointer"
            >
              <Receipt className="w-3.5 h-3.5" />
              Sổ Cái Master Folio
            </button>
          </div>
        </div>

        {/* Drawer Body */}
        <div className="flex-1 overflow-y-auto scrollbar-none p-6 space-y-6">
          {activeTab === 'INFO' ? (
            <div className="space-y-6">
              {/* Alert: Deposit due / Cutoff status */}
              {contract.status === 'TENTATIVE' && (
                <div
                  className={`p-4 rounded-xl border flex items-start gap-3 ${isDepositExpired
                    ? 'bg-red-50 border-red-300 text-red-800'
                    : 'bg-amber-50 border-amber-300 text-amber-800'
                    }`}
                >
                  {isDepositExpired ? (
                    <ShieldAlert className="w-5 h-5 text-red-600 shrink-0 mt-0.5" />
                  ) : (
                    <AlertTriangle className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
                  )}
                  <div>
                    <h4 className="text-xs font-black uppercase tracking-wider">
                      {isDepositExpired
                        ? 'Cảnh báo: Đã quá hạn giữ chỗ đặt cọc!'
                        : 'Lưu ý thời hạn đặt cọc 50% theo Điều 328 BLDS'}
                    </h4>
                    <p className="text-xs mt-1 leading-relaxed">
                      Hạn chót đặt cọc:{' '}
                      <strong>
                        {contract.depositDueDate
                          ? new Date(contract.depositDueDate).toLocaleString('vi-VN', {
                              day: '2-digit',
                              month: '2-digit',
                              year: 'numeric',
                              hour: '2-digit',
                              minute: '2-digit',
                            })
                          : '3 ngày kể từ ngày tạo'}
                      </strong>
                      {contract.cutoffDate && (
                        <>
                          {' '}· Hạn Cut-off danh sách phòng:{' '}
                          <strong>
                            {new Date(contract.cutoffDate).toLocaleString('vi-VN', {
                              day: '2-digit',
                              month: '2-digit',
                              year: 'numeric',
                              hour: '2-digit',
                              minute: '2-digit',
                            })}
                          </strong>
                        </>
                      )}
                      .{' '}
                      {isDepositExpired
                        ? 'Hợp đồng chưa nhận được tiền cọc, vui lòng liên hệ khách hoặc hủy hợp đồng để trả phòng về Public Inventory.'
                        : 'Vui lòng đôn đốc khách thanh toán cọc tối thiểu 50% để chuyển sang trạng thái DEPOSIT_PAID.'}
                    </p>
                  </div>
                </div>
              )}

              {contract.status === 'DEPOSIT_PAID' && isCutoffPassed && (
                <div className="p-4 rounded-xl border bg-red-50 border-red-300 text-red-800 flex items-start gap-3">
                  <ShieldAlert className="w-5 h-5 text-red-600 shrink-0 mt-0.5" />
                  <div>
                    <h4 className="text-xs font-black uppercase tracking-wider">
                      Cảnh báo: Đã qua mốc Cut-off Date chốt danh sách phòng!
                    </h4>
                    <p className="text-xs mt-1 leading-relaxed">
                      Mốc Cut-off:{' '}
                      <strong>
                        {contract.cutoffDate
                          ? new Date(contract.cutoffDate).toLocaleString('vi-VN', {
                              day: '2-digit',
                              month: '2-digit',
                              year: 'numeric',
                              hour: '2-digit',
                              minute: '2-digit',
                            })
                          : 'N/A'}
                      </strong>
                      . Vui lòng hoàn tất import Rooming List hoặc giải phóng các phòng chưa sử dụng ở tab Room Blocks.
                    </p>
                  </div>
                </div>
              )}

              {/* Master Folio Linked Badge */}
              {contract.masterFolioNumber && (
                <div className="p-4 bg-blue-50 border border-blue-200 rounded-xl flex items-center justify-between">
                  <div className="flex items-center gap-2.5">
                    <Receipt className="w-5 h-5 text-blue-600" />
                    <div>
                      <span className="text-xs font-bold text-blue-900 block">
                        Đã kích hoạt Master Folio Quyết toán đoàn:
                      </span>
                      <span className="font-mono text-sm font-black text-blue-700">
                        {contract.masterFolioNumber}
                      </span>
                    </div>
                  </div>
                  <span className="text-xs font-semibold text-blue-600 bg-white px-2.5 py-1 rounded-lg border border-blue-200">
                    Sổ cái công ty
                  </span>
                </div>
              )}

              {/* Financial & Deposit Status Card */}
              <div className="bg-neutral-50 border border-neutral-200 rounded-2xl p-5 space-y-4">
                <div className="flex items-center justify-between">
                  <h3 className="text-xs font-black uppercase text-neutral-800 tracking-wider flex items-center gap-2">
                    <DollarSign className="w-4 h-4 text-red-600" />
                    Tiến Độ Thanh Toán Tiền Cọc (Tối thiểu 50%)
                  </h3>
                  <span className="text-xs font-bold text-neutral-600">
                    {depositPercent}% hoàn thành
                  </span>
                </div>

                {/* Progress bar */}
                <div className="w-full bg-neutral-200 h-3 rounded-full overflow-hidden">
                  <div
                    className={`h-full transition-all duration-500 rounded-full ${depositPercent >= 100 ? 'bg-green-600' : 'bg-red-600'
                      }`}
                    style={{ width: `${depositPercent}%` }}
                  />
                </div>

                <div className="grid grid-cols-3 gap-3 text-center pt-2">
                  <div className="p-3 bg-white rounded-xl border border-neutral-200">
                    <span className="block text-[11px] font-bold text-neutral-500 uppercase">
                      Tổng giá trị hợp đồng
                    </span>
                    <span className="text-sm font-black text-neutral-900 mt-1 block">
                      {Number(contract.totalContractValue).toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                  <div className="p-3 bg-white rounded-xl border border-neutral-200">
                    <span className="block text-[11px] font-bold text-neutral-500 uppercase">
                      Yêu cầu cọc ({contract.depositRate}%)
                    </span>
                    <span className="text-sm font-black text-red-600 mt-1 block">
                      {Number(contract.depositAmount).toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                  <div className="p-3 bg-white rounded-xl border border-neutral-200">
                    <span className="block text-[11px] font-bold text-neutral-500 uppercase">
                      Đã thanh toán
                    </span>
                    <span className="text-sm font-black text-green-600 mt-1 block">
                      {Number(contract.depositPaidAmount).toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                </div>

                {/* Form xác nhận cọc */}
                {contract.status === 'TENTATIVE' && (
                  <form onSubmit={handleDepositSubmit} className="pt-3 border-t border-neutral-200 space-y-3">
                    <h4 className="text-xs font-black uppercase text-neutral-700 tracking-wider flex items-center gap-1.5">
                      <CreditCard className="w-4 h-4 text-green-600" />
                      Ghi nhận đặt cọc 50%
                    </h4>

                    {depositError && (
                      <p className="text-xs font-bold text-red-600 bg-red-50 p-2 rounded-lg">
                        {depositError}
                      </p>
                    )}

                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                      <div>
                        <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                          Số tiền cọc thực nhận (VNĐ) *
                        </label>
                        <input
                          type="number"
                          min="1"
                          step="any"
                          value={depositAmount}
                          onChange={(e) => setDepositAmount(e.target.value)}
                          required
                          className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-xs font-bold focus:ring-2 focus:ring-red-500 focus:outline-none"
                        />
                      </div>
                      <div>
                        <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                          Mã giao dịch ngân hàng / Số phiếu thu *
                        </label>
                        <input
                          type="text"
                          value={transactionRef}
                          onChange={(e) => setTransactionRef(e.target.value)}
                          placeholder="VD: FT2611049928..."
                          required
                          className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-xs font-semibold focus:ring-2 focus:ring-red-500 focus:outline-none"
                        />
                      </div>
                    </div>

                    <div>
                      <label className="block text-[11px] font-bold text-neutral-600 uppercase mb-1">
                        Ghi chú phiếu thu cọc
                      </label>
                      <input
                        type="text"
                        value={depositNotes}
                        onChange={(e) => setDepositNotes(e.target.value)}
                        placeholder="VD: Thu cọc 50% qua chuyển khoản Vietcombank..."
                        className="w-full h-10 px-3 bg-white border border-neutral-300 rounded-xl text-xs font-semibold focus:ring-2 focus:ring-red-500 focus:outline-none"
                      />
                    </div>

                    {vnpayError && (
                      <p className="text-xs font-bold text-red-600 bg-red-50 p-2 rounded-lg">
                        {vnpayError}
                      </p>
                    )}

                    <div className="flex flex-wrap items-center justify-end gap-3 pt-1">
                      <button
                        type="button"
                        onClick={handleCreateVnPayStaff}
                        disabled={isCreatingVnPay}
                        className="h-10 px-4 bg-red-600 hover:bg-red-700 text-white rounded-xl text-xs font-bold uppercase transition-colors cursor-pointer disabled:opacity-50 flex items-center gap-1.5 shadow-xs"
                      >
                        <ExternalLink className="w-4 h-4" />
                        {isCreatingVnPay ? 'Đang mở VNPAY...' : 'Tạo Phiên VNPAY Sandbox (Quét Tại Quầy)'}
                      </button>

                      <button
                        type="submit"
                        disabled={isDepositing}
                        className="h-10 px-5 bg-green-600 hover:bg-green-700 text-white rounded-xl text-xs font-bold uppercase transition-colors cursor-pointer disabled:opacity-50 flex items-center gap-1.5"
                      >
                        {isDepositing ? 'Đang xử lý...' : 'Xác Nhận Thu Cọc Thủ Công'}
                      </button>
                    </div>
                  </form>
                )}
              </div>

              {/* Bóc tách Thuế phí chi tiết */}
              <div className="p-4 bg-white border border-neutral-200 rounded-xl space-y-2 text-xs">
                <h4 className="font-black uppercase text-neutral-800 tracking-wider mb-2 flex items-center gap-1.5">
                  <FileText className="w-4 h-4 text-neutral-600" />
                  Bóc Tách Thuế Phí Hợp Đồng
                </h4>
                <div className="flex justify-between py-1 border-b border-neutral-100">
                  <span className="text-neutral-500">Tiền phòng thuần:</span>
                  <span className="font-semibold text-neutral-800">
                    {Number(contract.subtotalAmount).toLocaleString('vi-VN')} đ
                  </span>
                </div>
                <div className="flex justify-between py-1 border-b border-neutral-100">
                  <span className="text-neutral-500">Phí phục vụ ({contract.serviceFeeRate}%):</span>
                  <span className="font-semibold text-neutral-800">
                    {Number(contract.serviceFeeAmount).toLocaleString('vi-VN')} đ
                  </span>
                </div>
                <div className="flex justify-between py-1 border-b border-neutral-100">
                  <span className="text-neutral-500">
                    Thuế GTGT / VAT ({contract.vatRate}%
                    {(Number(contract.vatRate) % 1 !== 0 || ![0, 5, 8, 10].includes(Number(contract.vatRate))) &&
                      ' · TB nhiều mức theo đêm'}
                    ):
                  </span>
                  <span className="font-semibold text-neutral-800">
                    {Number(contract.vatAmount).toLocaleString('vi-VN')} đ
                  </span>
                </div>
                <div className="flex justify-between pt-1 font-bold">
                  <span className="text-neutral-900">Tổng giá trị thanh toán:</span>
                  <span className="text-red-600 text-sm">
                    {Number(contract.totalContractValue).toLocaleString('vi-VN')} đ
                  </span>
                </div>
              </div>

              {/* Lịch trình & Ghi chú */}
              <div className="p-4 bg-neutral-100 rounded-xl border border-neutral-200 text-xs text-neutral-600 space-y-1">
                <div className="flex items-center gap-2 font-medium">
                  <Calendar className="w-4 h-4 text-neutral-500" />
                  <span>
                    Check-in: <strong>{contract.checkInDate}</strong> | Check-out:{' '}
                    <strong>{contract.checkOutDate}</strong> ({contract.totalRooms} phòng, {contract.totalGuests} khách)
                  </span>
                </div>
                {contract.specialRequests && (
                  <p className="pt-2 text-neutral-500 italic">
                    Yêu cầu đặc biệt: "{contract.specialRequests}"
                  </p>
                )}
              </div>
            </div>
          ) : (
            /* ROOM BLOCKS TAB */
            <div className="space-y-4">
              <div className="bg-neutral-50 p-4 rounded-xl border border-neutral-200">
                <h4 className="text-xs font-black uppercase text-neutral-900 tracking-wider">
                  Quỹ Phòng Đoàn (Room Blocks - API Realtime)
                </h4>
                <p className="text-[11px] text-neutral-500 mt-0.5">
                  Theo dõi số lượng phòng đã block, đã gán khách và thao tác giải phóng phòng quá hạn Cut-off về Public Inventory.
                </p>
              </div>

              {isLoadingBlocks ? (
                <div className="p-12 text-center text-neutral-400 font-medium">
                  Đang tải danh sách Room Blocks từ server...
                </div>
              ) : roomBlocks.length === 0 ? (
                <div className="p-12 text-center border-2 border-dashed border-neutral-200 rounded-2xl text-xs font-medium text-neutral-500">
                  Chưa có Room Block nào được tạo cho hợp đồng này.
                </div>
              ) : (
                <div className="border border-neutral-200 rounded-xl overflow-hidden bg-white shadow-2xs">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-neutral-900 text-white font-black uppercase tracking-wider text-[11px]">
                      <tr>
                        <th className="p-3">Hạng phòng</th>
                        <th className="p-3 text-center">Phòng Block</th>
                        <th className="p-3 text-center">Đã Pick-up</th>
                        <th className="p-3 text-center">Đã Nhả</th>
                        <th className="p-3 text-right">Đơn giá/đêm</th>
                        <th className="p-3 text-right">Thao tác</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-neutral-200">
                      {roomBlocks.map((b) => (
                        <tr key={b.id} className="hover:bg-neutral-50/70">
                          <td className="p-3 font-bold text-neutral-900">
                            {b.roomTypeName || `Hạng phòng #${b.hotelRoomTypeId}`}
                          </td>
                          <td className="p-3 text-center font-black text-neutral-900">
                            {b.blockedRooms}
                          </td>
                          <td className="p-3 text-center font-bold text-green-600">
                            {b.pickedUpRooms}
                          </td>
                          <td className="p-3 text-center font-bold text-neutral-400">
                            {b.releasedRooms}
                          </td>
                          <td className="p-3 text-right font-semibold text-neutral-800">
                            {Number(b.negotiatedRatePerNight).toLocaleString('vi-VN')} đ
                          </td>
                          <td className="p-3 text-right">
                            {b.blockedRooms - b.pickedUpRooms - b.releasedRooms > 0 && (
                              <button
                                type="button"
                                onClick={() => handleReleaseBlock(b.id)}
                                className="px-2.5 py-1 bg-red-50 hover:bg-red-100 text-red-600 rounded-lg text-[11px] font-bold uppercase transition-colors cursor-pointer"
                              >
                                Nhả Cut-off
                              </button>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
        </div>

        {/* Drawer Footer */}
        <div className="p-4 bg-neutral-50 border-t border-neutral-200 flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            {(() => {
              const roles = getUserRoles();
              const canCancelOrNoShow = roles.some((r) =>
                ['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'SALES_GROUP'].includes(r)
              );
              return canCancelOrNoShow && (contract.status === 'TENTATIVE' ||
                contract.status === 'DEPOSIT_PAID' ||
                contract.status === 'ROOMING_LIST_ATTACHED');
            })() && (
              <button
                type="button"
                onClick={() => setShowTieredCancelModal(true)}
                className="h-10 px-4 rounded-xl border border-red-300 text-red-600 hover:bg-red-50 font-bold text-xs uppercase transition-colors cursor-pointer flex items-center gap-1.5"
              >
                <Ban className="w-4 h-4" />
                Hủy Hợp Đồng
              </button>
            )}

            {(contract.status === 'DEPOSIT_PAID' ||
              contract.status === 'ROOMING_LIST_ATTACHED' ||
              contract.status === 'IN_HOUSE') && (
              <button
                type="button"
                onClick={() => setIsGroupCheckInOpen(true)}
                className="h-10 px-4 rounded-xl bg-red-600 hover:bg-red-700 text-white font-bold text-xs uppercase transition-colors cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <KeyRound className="w-4 h-4" />
                Check-in Toàn Đoàn
              </button>
            )}

            {(contract.status === 'IN_HOUSE' || contract.status === 'SETTLED') && (
              <button
                type="button"
                onClick={() => setIsGroupCheckOutOpen(true)}
                className="h-10 px-4 rounded-xl bg-neutral-900 hover:bg-black text-white font-bold text-xs uppercase transition-colors cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <LogOut className="w-4 h-4 text-red-400" />
                Check-out Toàn Đoàn
              </button>
            )}

            {(() => {
              const roles = getUserRoles();
              const canCancelOrNoShow = roles.some((r) =>
                ['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'SALES_GROUP'].includes(r)
              );
              return canCancelOrNoShow && (contract.status === 'DEPOSIT_PAID' || contract.status === 'ROOMING_LIST_ATTACHED');
            })() && (
              <button
                type="button"
                onClick={() => {
                  setNoShowError(null);
                  setShowNoShowModal(true);
                }}
                className="h-10 px-4 rounded-xl bg-neutral-900 hover:bg-black text-white font-bold text-xs uppercase transition-colors cursor-pointer flex items-center gap-1.5 shadow-xs"
              >
                <AlertTriangle className="w-4 h-4 text-amber-400" />
                Báo Khách Vắng Mặt (No-Show)
              </button>
            )}
          </div>
          <button
            type="button"
            onClick={onClose}
            className="h-10 px-5 rounded-xl bg-neutral-200 hover:bg-neutral-300 font-bold text-xs text-neutral-700 transition-colors cursor-pointer"
          >
            Đóng lại
          </button>
        </div>
      </div>

      {/* Modal Hủy Hợp Đồng Đoàn Bậc Thang (SRS D.428) */}
      {contract && showTieredCancelModal && (
        <CancelGroupContractModal
          isOpen={showTieredCancelModal}
          onClose={() => setShowTieredCancelModal(false)}
          target={{
            contractId: contract.id,
            contractNumber: contract.contractNumber,
            companyName: contract.companyName,
            groupName: contract.groupName,
          }}
          onSuccess={async () => {
            setShowTieredCancelModal(false);
            await onRefresh();
            onClose();
          }}
        />
      )}

      {/* Modal Báo Khách Đoàn Vắng Mặt (No-Show) */}
      {contract && (
        <ConfirmModal
          isOpen={showNoShowModal}
          onClose={() => {
            setNoShowError(null);
            setShowNoShowModal(false);
          }}
          onConfirm={handleConfirmNoShow}
          title="Xác Nhận Khách Đoàn Vắng Mặt (No-Show)"
          description={`Bạn có chắc chắn muốn xác nhận No-Show cho hợp đồng ${contract.contractNumber}? Toàn bộ tiền cọc (${Number(contract.depositPaidAmount).toLocaleString('vi-VN')} đ) sẽ bị tịch thu theo Điều 328 BLDS 2015, toàn bộ phòng sẽ được giải phóng và hồ sơ tạm trú BCA sẽ bị rút khỏi hàng đợi.`}
          confirmText="Xác Nhận No-Show & Thu Cọc"
          cancelText="Đóng lại"
          variant="danger"
          icon={<UserX className="w-6 h-6 text-red-600" />}
          isLoading={isSubmittingNoShow}
        >
          <div className="space-y-3">
            <div>
              <label
                htmlFor="group-noshow-reason"
                className="block text-xs font-bold text-neutral-700 uppercase mb-1"
              >
                Lý do ghi nhận No-Show
              </label>
              <input
                id="group-noshow-reason"
                type="text"
                value={noShowReason}
                onChange={(e) => {
                  setNoShowReason(e.target.value);
                  if (noShowError) setNoShowError(null);
                }}
                placeholder="VD: Quá 23:59 đêm check-in đoàn không đến..."
                className="w-full h-10 px-3 border border-neutral-300 rounded-xl text-xs font-medium focus:ring-2 focus:ring-red-500 focus:outline-none"
              />
            </div>
            {noShowError && (
              <div
                role="alert"
                className="flex items-start gap-2 px-3 py-2.5 rounded-xl bg-red-50 border border-red-200 text-red-700 text-xs font-medium"
              >
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-red-600" />
                <span>{noShowError}</span>
              </div>
            )}
          </div>
        </ConfirmModal>
      )}

      {/* Modal Nhả Quỹ Phòng Cut-off (Áp dụng ConfirmModal biến thể warning) */}
      <ConfirmModal
        isOpen={releaseBlockId !== null}
        onClose={() => {
          setReleaseError(null);
          setReleaseBlockId(null);
        }}
        onConfirm={handleConfirmReleaseBlock}
        title="Giải Phóng Quỹ Phòng Cut-off"
        description="Bạn có chắc chắn muốn giải phóng các phòng chưa gán về lại quỹ phòng bán công khai (Public Inventory)? Thao tác này sẽ cập nhật số lượng phòng khả dụng của khách sạn ngay lập tức."
        confirmText="Giải Phóng Phòng"
        cancelText="Hủy bỏ"
        variant="warning"
        isLoading={isReleasing}
      >
        {releaseError && (
          <div
            role="alert"
            className="flex items-start gap-2 px-3 py-2.5 rounded-xl bg-red-50 border border-red-200 text-red-700 text-xs font-medium"
          >
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-red-600" />
            <span>{releaseError}</span>
          </div>
        )}
      </ConfirmModal>
      {/* Sổ Cái Master Folio Modal */}
      {contract && (
        <MasterFolioModal
          isOpen={isMasterFolioOpen}
          onClose={() => setIsMasterFolioOpen(false)}
          contractId={contract.id}
        />
      )}

      {/* Modal Nhập Rooming List */}
      {contract && isRoomingListOpen && (
        <RoomingListImportModal
          isOpen={isRoomingListOpen}
          onClose={() => setIsRoomingListOpen(false)}
          contract={contract}
          onSuccess={async () => {
            setIsRoomingListOpen(false);
            await onRefresh();
          }}
        />
      )}

      {/* Modal Check-in Toàn Đoàn */}
      {contract && isGroupCheckInOpen && (
        <GroupCheckInModal
          isOpen={isGroupCheckInOpen}
          onClose={() => setIsGroupCheckInOpen(false)}
          contractId={contract.id}
          onSuccess={async () => {
            await onRefresh();
          }}
        />
      )}

      {/* Modal Check-out Toàn Đoàn */}
      {contract && isGroupCheckOutOpen && (
        <GroupCheckOutModal
          isOpen={isGroupCheckOutOpen}
          onClose={() => setIsGroupCheckOutOpen(false)}
          contractId={contract.id}
          onSuccess={async () => {
            await onRefresh();
          }}
        />
      )}
      {!onNotify && <ToastContainer toasts={fallbackToasts} onDismiss={dismissFallbackToast} />}
    </div>,
    document.body
  );
};
