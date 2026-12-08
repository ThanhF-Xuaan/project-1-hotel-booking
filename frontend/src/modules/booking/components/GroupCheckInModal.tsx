import React, { useEffect, useMemo, useState } from 'react';
import { createPortal } from 'react-dom';
import {
  AlertTriangle,
  BedDouble,
  CheckCircle2,
  Clock,
  KeyRound,
  Lock,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import { groupBookingService } from '../services/groupBooking.service';
import { bookingService } from '../services/booking.service';
import type {
  GroupCheckInPreviewResponse,
  GroupCheckInResultResponse,
  RoomCheckInPreviewItem,
} from '../types/groupBooking.types';
import { hasAnyRole } from '../../auth/utils/token.utils';
import { StayGuestsModal } from './StayGuestsModal';

export interface GroupCheckInModalProps {
  isOpen: boolean;
  onClose: () => void;
  contractId?: number;
  bookingId?: number;
  onSuccess?: () => void | Promise<void>;
}

export const GroupCheckInModal: React.FC<GroupCheckInModalProps> = (props) =>
  props.isOpen ? (
    <GroupCheckInModalContent
      key={`${props.contractId ?? 'none'}:${props.bookingId ?? 'none'}`}
      {...props}
    />
  ) : null;

const GroupCheckInModalContent: React.FC<GroupCheckInModalProps> = ({
  onClose,
  contractId,
  bookingId,
  onSuccess,
}) => {
  const [preview, setPreview] = useState<GroupCheckInPreviewResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isAssigning, setIsAssigning] = useState(false);
  const [isCheckingIn, setIsCheckingIn] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<GroupCheckInResultResponse | null>(null);

  const [selectedRoomIds, setSelectedRoomIds] = useState<Set<number>>(new Set());
  const [draftAssignments, setDraftAssignments] = useState<Record<number, number>>({});
  const [allowPartial, setAllowPartial] = useState(true);
  const [enforceLegalCheck, setEnforceLegalCheck] = useState(true);
  const [allowMissingIdException, setAllowMissingIdException] = useState(false);
  const [missingIdExceptionReason, setMissingIdExceptionReason] = useState('');
  const [overrideLockCheckin, setOverrideLockCheckin] = useState(false);
  const [lockOverrideReason, setLockOverrideReason] = useState('');

  // Early check-in surcharge & routing state
  const [earlyCheckinDecision, setEarlyCheckinDecision] = useState<'NONE' | 'APPLY' | 'WAIVE'>('NONE');
  const [surchargeRoutingTarget, setSurchargeRoutingTarget] = useState<'MASTER' | 'SUB_FOLIO'>(
    contractId ? 'MASTER' : 'SUB_FOLIO'
  );
  const [waiveReason, setWaiveReason] = useState('');

  // Inline StayGuestsModal & quick filter
  const [roomFilter, setRoomFilter] = useState<'ALL' | 'MISSING_BCA' | 'NOT_READY'>('ALL');
  const [guestEditTarget, setGuestEditTarget] = useState<{
    bookingRoomId: number;
    roomId?: number;
    roomNumber?: string;
    leadGuestName?: string;
  } | null>(null);

  const isManager = hasAnyRole(['PROPERTY_MANAGER', 'CHAIN_ADMIN']);

  const applyPreviewData = (data: GroupCheckInPreviewResponse) => {
    setPreview(data);
    const nextAssignments: Record<number, number> = {};
    const nextSelected = new Set<number>();
    data.rooms.forEach((r) => {
      if (r.roomInstanceId) {
        nextAssignments[r.bookingRoomId] = r.roomInstanceId;
      } else if (r.suggestedRoomInstanceId) {
        nextAssignments[r.bookingRoomId] = r.suggestedRoomInstanceId;
      }
      if (r.bookingRoomStatus === 'EXPECTED') {
        nextSelected.add(r.bookingRoomId);
      }
    });
    setDraftAssignments(nextAssignments);
    setSelectedRoomIds(nextSelected);
  };

  const fetchPreview = async () => {
    setIsLoading(true);
    setError(null);
    try {
      const res = contractId
        ? await groupBookingService.previewCheckIn(contractId)
        : await bookingService.previewBatchCheckIn(bookingId!);
      if (res.result) {
        applyPreviewData(res.result);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        'Không thể tải thông tin chuẩn bị Check-in.';
      setError(msg);
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const res = contractId
          ? await groupBookingService.previewCheckIn(contractId)
          : await bookingService.previewBatchCheckIn(bookingId!);
        if (!cancelled && res.result) {
          applyPreviewData(res.result);
        }
      } catch (err: unknown) {
        if (!cancelled) {
          const msg =
            (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
            'Không thể tải thông tin chuẩn bị Check-in.';
          setError(msg);
        }
      } finally {
        if (!cancelled) {
          setIsLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [contractId, bookingId]);

  const handleAutoAssignReady = async () => {
    setIsAssigning(true);
    setError(null);
    try {
      const res = contractId
        ? await groupBookingService.batchAssignRooms(contractId, { autoAssign: true })
        : await bookingService.batchAssignRooms(bookingId!, { autoAssign: true });
      if (res.result) {
        applyPreviewData(res.result);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        'Không thể tự động xếp phòng.';
      setError(msg);
    } finally {
      setIsAssigning(false);
    }
  };

  const handleSaveManualAssignments = async () => {
    if (!preview) return;
    const changed = preview.rooms
      .filter((r) => r.bookingRoomStatus === 'EXPECTED')
      .map((r) => ({
        bookingRoomId: r.bookingRoomId,
        roomInstanceId: draftAssignments[r.bookingRoomId],
      }))
      .filter(
        (item) =>
          Boolean(item.roomInstanceId) &&
          preview.rooms.find((r) => r.bookingRoomId === item.bookingRoomId)?.roomInstanceId !==
            item.roomInstanceId
      );

    if (changed.length === 0) {
      return;
    }

    setIsAssigning(true);
    setError(null);
    try {
      const res = contractId
        ? await groupBookingService.batchAssignRooms(contractId, {
            autoAssign: false,
            assignments: changed,
          })
        : await bookingService.batchAssignRooms(bookingId!, {
            autoAssign: false,
            assignments: changed,
          });
      if (res.result) {
        applyPreviewData(res.result);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        'Không thể lưu phân phòng.';
      setError(msg);
    } finally {
      setIsAssigning(false);
    }
  };

  const hasPendingManualChanges = useMemo(() => {
    if (!preview) return false;
    return preview.rooms.some(
      (r) =>
        r.bookingRoomStatus === 'EXPECTED' &&
        Boolean(draftAssignments[r.bookingRoomId]) &&
        draftAssignments[r.bookingRoomId] !== r.roomInstanceId
    );
  }, [preview, draftAssignments]);

  const handleConfirmCheckIn = async () => {
    if (!preview) return;
    setIsCheckingIn(true);
    setError(null);
    try {
      // Nếu có lựa chọn phòng vật lý chưa lưu, gán trước khi check-in
      if (hasPendingManualChanges) {
        await handleSaveManualAssignments();
      }
      const targetIds = Array.from(selectedRoomIds);
      const isEarlyApplicable = Boolean(preview.earlyCheckinSummary?.applicable);
      const payload = {
        bookingRoomIds: targetIds,
        allowPartial,
        enforceLegalCheck,
        allowMissingIdException: isManager ? allowMissingIdException : false,
        missingIdExceptionReason: allowMissingIdException ? missingIdExceptionReason.trim() : undefined,
        overrideLockCheckin: isManager ? overrideLockCheckin : false,
        lockOverrideReason: overrideLockCheckin ? lockOverrideReason.trim() : undefined,
        earlyCheckinDecision: isEarlyApplicable ? earlyCheckinDecision : 'NONE',
        surchargeRoutingTarget:
          isEarlyApplicable && earlyCheckinDecision === 'APPLY' ? surchargeRoutingTarget : undefined,
        waiveReason:
          isEarlyApplicable && earlyCheckinDecision === 'WAIVE' ? waiveReason.trim() : undefined,
      };
      const res = contractId
        ? await groupBookingService.checkInGroup(contractId, payload)
        : await bookingService.batchCheckIn(bookingId!, payload);

      if (res.result) {
        setResult(res.result);
        await fetchPreview();
        if (onSuccess) {
          await onSuccess();
        }
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        'Check-in thất bại. Vui lòng kiểm tra lại điều kiện phòng và hồ sơ lưu trú.';
      setError(msg);
    } finally {
      setIsCheckingIn(false);
    }
  };

  const toggleRoomSelect = (bookingRoomId: number) => {
    setSelectedRoomIds((prev) => {
      const next = new Set(prev);
      if (next.has(bookingRoomId)) next.delete(bookingRoomId);
      else next.add(bookingRoomId);
      return next;
    });
  };

  const getCandidateOptionsForRoom = (room: RoomCheckInPreviewItem) => {
    if (!preview) return [];
    const usedByOthers = new Set(
      preview.rooms
        .filter((r) => r.bookingRoomId !== room.bookingRoomId)
        .map((r) => draftAssignments[r.bookingRoomId] ?? r.roomInstanceId)
        .filter((id): id is number => Boolean(id))
    );
    return preview.availableCandidates.filter((c) => {
      const isCurrent = c.roomInstanceId === room.roomInstanceId;
      const sameType = !room.hotelRoomTypeId || !c.hotelRoomTypeId || c.hotelRoomTypeId === room.hotelRoomTypeId;
      return isCurrent || (sameType && c.isAvailable && !usedByOthers.has(c.roomInstanceId));
    });
  };

  const handleOpenInlineGuests = async (room: RoomCheckInPreviewItem) => {
    if (!preview?.hotelId) return;
    setError(null);
    let effectiveRoomId = room.roomInstanceId;
    let effectiveRoomNumber = room.roomNumber;

    // Nếu phòng chưa được lưu gán phòng vật lý nhưng có draft selection/gợi ý, lưu gán phòng trước để mở StayGuestsModal đầy đủ
    if (!effectiveRoomId) {
      const draftId = draftAssignments[room.bookingRoomId] ?? room.suggestedRoomInstanceId;
      if (!draftId) {
        setError(
          'Phòng chưa có phòng vật lý. Vui lòng chọn phòng vật lý ở cột bên trái (hoặc bấm "Tự động xếp phòng READY") trước khi khai báo khách.'
        );
        return;
      }
      setIsAssigning(true);
      try {
        const assignPayload = {
          autoAssign: false,
          assignments: [{ bookingRoomId: room.bookingRoomId, roomInstanceId: draftId }],
        };
        const res = contractId
          ? await groupBookingService.batchAssignRooms(contractId, assignPayload)
          : await bookingService.batchAssignRooms(bookingId!, assignPayload);
        if (res.result) {
          applyPreviewData(res.result);
          const updatedRoom = res.result.rooms.find((r) => r.bookingRoomId === room.bookingRoomId);
          effectiveRoomId = updatedRoom?.roomInstanceId ?? draftId;
          effectiveRoomNumber = updatedRoom?.roomNumber ?? effectiveRoomNumber;
        }
      } catch (err: unknown) {
        const msg =
          (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
          'Không thể gán phòng vật lý trước khi mở hồ sơ khách.';
        setError(msg);
        return;
      } finally {
        setIsAssigning(false);
      }
    }

    setGuestEditTarget({
      bookingRoomId: room.bookingRoomId,
      roomId: effectiveRoomId,
      roomNumber: effectiveRoomNumber,
      leadGuestName: room.guestNames[0],
    });
  };

  const filteredRooms = useMemo(() => {
    if (!preview) return [];
    if (roomFilter === 'MISSING_BCA') {
      return preview.rooms.filter((r) => !r.legalReady);
    }
    if (roomFilter === 'NOT_READY') {
      return preview.rooms.filter((r) => r.bookingRoomStatus === 'EXPECTED' && !r.eligibleForCheckIn);
    }
    return preview.rooms;
  }, [preview, roomFilter]);

  const formatVnd = (amount?: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  const earlySummary = preview?.earlyCheckinSummary;
  const needsEarlyDecision = Boolean(earlySummary?.applicable);
  const earlyDecisionInvalid =
    needsEarlyDecision &&
    (earlyCheckinDecision === 'NONE' ||
      (earlyCheckinDecision === 'WAIVE' && !waiveReason.trim()));

  return createPortal(
    <div className="fixed inset-0 z-[9999] flex items-center justify-center bg-black/60 backdrop-blur-xs p-3 sm:p-4">
      <div className="w-full max-w-6xl max-h-[92vh] bg-white rounded-2xl shadow-2xl border border-neutral-200 flex flex-col overflow-hidden">
        {/* Header */}
        <div className="bg-neutral-900 text-white px-6 py-4 flex items-center justify-between border-b border-neutral-800 shrink-0">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-red-600 text-white flex items-center justify-center shadow-sm">
              <KeyRound className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-black uppercase tracking-wide">
                {contractId ? 'Check-in Toàn Đoàn (Bulk Check-in)' : 'Xếp Phòng & Check-in Hàng Loạt'}
              </h2>
              <p className="text-xs text-neutral-400 mt-0.5">
                {preview?.contractNumber
                  ? `${preview.contractNumber} • ${preview.groupName || ''} • ${preview.checkInDate || ''} → ${preview.checkOutDate || ''}`
                  : preview?.bookingNumber
                    ? `Đơn ${preview.bookingNumber} • ${preview.checkInDate || ''} → ${preview.checkOutDate || ''}`
                    : 'Đang tải thông tin đoàn...'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-2 text-neutral-400 hover:text-white rounded-xl hover:bg-neutral-800 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-6 space-y-4">
          {isLoading ? (
            <div className="py-12 text-center text-sm text-neutral-500 flex items-center justify-center gap-2">
              <RefreshCw className="w-4 h-4 animate-spin text-red-600" />
              Đang kiểm tra quỹ phòng, RoomSlot (Sparse Data) và hồ sơ pháp lý BCA...
            </div>
          ) : (
            <>
              {preview?.lockCheckin && (
                <div className="p-4 rounded-xl bg-red-50 border border-red-300 text-red-900 space-y-2">
                  <div className="flex items-center gap-2 text-xs font-black uppercase">
                    <Lock className="w-4 h-4 text-red-600" />
                    Cảnh báo: Hợp đồng đang bị khóa Check-in (LOCK_CHECKIN)
                  </div>
                  <p className="text-xs">
                    Hợp đồng chưa hoàn tất nghĩa vụ thanh toán trước khi nhận phòng theo quy định.
                  </p>
                  {isManager && (
                    <div className="pt-1 space-y-2">
                      <label className="inline-flex items-center gap-2 text-xs font-semibold cursor-pointer">
                        <input
                          type="checkbox"
                          checked={overrideLockCheckin}
                          onChange={(e) => setOverrideLockCheckin(e.target.checked)}
                          className="rounded border-red-400 text-red-600"
                        />
                        Quản lý mở khóa / ghi đè LOCK_CHECKIN
                      </label>
                      {overrideLockCheckin && (
                        <input
                          type="text"
                          value={lockOverrideReason}
                          onChange={(e) => setLockOverrideReason(e.target.value)}
                          placeholder="Nhập lý do mở khóa Check-in (bắt buộc)..."
                          className="w-full px-3 py-2 text-xs bg-white border border-red-300 rounded-xl"
                        />
                      )}
                    </div>
                  )}
                </div>
              )}

              {error && (
                <div className="p-3.5 rounded-xl bg-red-50 border border-red-200 text-red-700 text-xs font-semibold flex items-start gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-red-600" />
                  <span>{error}</span>
                </div>
              )}

              {result && (
                <div className="p-4 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900 space-y-2 text-xs">
                  <div className="font-bold flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                    Đã Check-in thành công {result.succeededCount}/{result.requestedCount} phòng • Đã đồng bộ{' '}
                    {result.lodgingSyncedGuestsCount} khách sang Hàng chờ BCA.
                  </div>
                  {result.failedCount > 0 && (
                    <ul className="list-disc pl-5 text-amber-800 space-y-0.5">
                      {result.outcomes
                        .filter((o) => !o.success)
                        .map((o) => (
                          <li key={o.bookingRoomId}>
                            {o.roomNumber}: {o.message}
                          </li>
                        ))}
                    </ul>
                  )}
                  {result.surchargeActionApplied && result.surchargeActionApplied !== 'NONE' && (
                    <div className="pt-1 border-t border-emerald-200 font-semibold text-emerald-800">
                      {result.surchargeActionApplied === 'APPLIED'
                        ? `Đã ghi nhận phụ thu nhận phòng sớm: ${formatVnd(result.totalSurchargeAdded)} (Đích: ${result.surchargeRoutingTarget === 'MASTER' ? 'Master Folio Công ty' : 'Sub-Folio Phòng'})`
                        : 'Đã ghi nhận miễn phụ thu nhận phòng sớm (WAIVED) vào nhật ký kiểm toán.'}
                    </div>
                  )}
                </div>
              )}

              {/* Banner Cảnh báo Nhận phòng sớm (EARLY_CHECKIN) */}
              {earlySummary?.applicable && (
                <div className="p-4 rounded-xl bg-amber-50 border border-amber-300 text-amber-950 space-y-3 text-xs">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="flex items-start gap-2.5">
                      <Clock className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
                      <div>
                        <div className="font-black uppercase text-amber-900">
                          Cảnh báo Nhận phòng sớm (Early Check-in) • {earlySummary.affectedRoomsCount} phòng phát sinh
                        </div>
                        <p className="text-amber-800 mt-0.5">
                          Giờ nhận phòng quy chuẩn: <strong>{earlySummary.standardCheckInTime || '14:00'}</strong>
                          {earlySummary.timeDifferenceMinutes ? ` (Sớm ~${Math.round((earlySummary.timeDifferenceMinutes / 60) * 10) / 10} giờ)` : ''}
                          {earlySummary.policyRule ? ` • ${earlySummary.policyRule}` : ''}
                        </p>
                      </div>
                    </div>
                    <div className="bg-white/90 border border-amber-200 rounded-xl px-3 py-2 text-right">
                      <div className="text-[11px] text-neutral-500">Tổng dự kiến toàn đoàn (đã gồm Phí DV & VAT)</div>
                      <div className="text-sm font-black text-red-600">
                        {formatVnd(earlySummary.totalEstimatedWithTax)}
                      </div>
                      <div className="text-[10px] text-neutral-500">
                        Chưa thuế: {formatVnd(earlySummary.totalEstimatedSubtotal)}
                      </div>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-4 pt-2 border-t border-amber-200">
                    <label className="inline-flex items-center gap-2 font-bold cursor-pointer">
                      <input
                        type="radio"
                        name="earlyCheckinDecision"
                        checked={earlyCheckinDecision === 'APPLY'}
                        onChange={() => setEarlyCheckinDecision('APPLY')}
                        className="text-red-600"
                      />
                      Áp dụng phụ thu theo biểu phí
                    </label>
                    <label className="inline-flex items-center gap-2 font-bold cursor-pointer">
                      <input
                        type="radio"
                        name="earlyCheckinDecision"
                        checked={earlyCheckinDecision === 'WAIVE'}
                        onChange={() => setEarlyCheckinDecision('WAIVE')}
                        className="text-red-600"
                      />
                      Miễn phụ thu (Waive theo hợp đồng / VIP)
                    </label>
                  </div>

                  {earlyCheckinDecision === 'APPLY' && (
                    <div className="flex flex-wrap items-center gap-4 bg-white border border-amber-200 rounded-xl p-2.5">
                      <span className="font-bold text-neutral-700">Đích thanh toán phụ thu:</span>
                      {contractId && (
                        <label className="inline-flex items-center gap-1.5 font-semibold text-neutral-800 cursor-pointer">
                          <input
                            type="radio"
                            name="earlyRoutingTarget"
                            checked={surchargeRoutingTarget === 'MASTER'}
                            onChange={() => setSurchargeRoutingTarget('MASTER')}
                            className="text-red-600"
                          />
                          Master Folio (Công ty thanh toán)
                        </label>
                      )}
                      <label className="inline-flex items-center gap-1.5 font-semibold text-neutral-800 cursor-pointer">
                        <input
                          type="radio"
                          name="earlyRoutingTarget"
                          checked={surchargeRoutingTarget === 'SUB_FOLIO'}
                          onChange={() => setSurchargeRoutingTarget('SUB_FOLIO')}
                          className="text-red-600"
                        />
                        Sub-Folio từng phòng (Khách tự thanh toán)
                      </label>
                    </div>
                  )}

                  {earlyCheckinDecision === 'WAIVE' && (
                    <input
                      type="text"
                      value={waiveReason}
                      onChange={(e) => setWaiveReason(e.target.value)}
                      placeholder="Nhập lý do miễn phụ thu nhận phòng sớm (VD: Điều khoản miễn Early Check-in hợp đồng B2B)..."
                      className="w-full px-3 py-2 text-xs bg-white border border-amber-300 rounded-xl"
                    />
                  )}
                </div>
              )}

              {/* Summary & Quick Actions Bar */}
              {preview && (
                <div className="flex flex-wrap items-center justify-between gap-3 bg-neutral-50 border border-neutral-200 rounded-xl p-3.5">
                  <div className="flex flex-wrap items-center gap-3 text-xs">
                    <span className="font-semibold text-neutral-700">
                      Tổng phòng: <strong className="text-neutral-900">{preview.totalRooms}</strong>
                    </span>
                    <span className="font-semibold text-blue-700">
                      Đã nhận: <strong>{preview.checkedInRooms}</strong>
                    </span>
                    <span className="font-semibold text-amber-700">
                      Chờ nhận: <strong>{preview.expectedRooms}</strong>
                    </span>
                    <span className="font-semibold text-emerald-700">
                      Đủ điều kiện Check-in: <strong>{preview.readyToCheckInRooms}</strong>
                    </span>
                    <div className="flex items-center gap-1 pl-2 border-l border-neutral-300">
                      <button
                        type="button"
                        onClick={() => setRoomFilter('ALL')}
                        className={`px-2 py-1 rounded-lg font-bold text-[11px] cursor-pointer ${
                          roomFilter === 'ALL' ? 'bg-neutral-900 text-white' : 'bg-white border border-neutral-200 text-neutral-600'
                        }`}
                      >
                        Tất cả ({preview.rooms.length})
                      </button>
                      <button
                        type="button"
                        onClick={() => setRoomFilter('MISSING_BCA')}
                        className={`px-2 py-1 rounded-lg font-bold text-[11px] cursor-pointer ${
                          roomFilter === 'MISSING_BCA' ? 'bg-red-600 text-white' : 'bg-white border border-neutral-200 text-red-700'
                        }`}
                      >
                        Thiếu BCA ({preview.rooms.filter((r) => !r.legalReady).length})
                      </button>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={isAssigning || preview.expectedRooms === 0}
                      onClick={handleAutoAssignReady}
                      className="px-3 py-2 rounded-xl bg-neutral-900 hover:bg-black text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer disabled:opacity-40"
                    >
                      <Sparkles className="w-3.5 h-3.5 text-amber-400" />
                      {isAssigning ? 'Đang xếp phòng...' : 'Tự động xếp phòng READY'}
                    </button>
                    {hasPendingManualChanges && (
                      <button
                        type="button"
                        disabled={isAssigning}
                        onClick={handleSaveManualAssignments}
                        className="px-3 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-bold cursor-pointer disabled:opacity-40"
                      >
                        Lưu gán phòng đã chọn
                      </button>
                    )}
                  </div>
                </div>
              )}

              {/* Rooms Table */}
              <div className="border border-neutral-200 rounded-xl overflow-x-auto">
                <table className="w-full text-xs text-left">
                  <thead className="bg-neutral-900 text-white uppercase text-[11px]">
                    <tr>
                      <th className="p-3 w-10 text-center">Chọn</th>
                      <th className="p-3">Phòng # / Hạng phòng</th>
                      <th className="p-3 min-w-[180px]">Phòng vật lý</th>
                      <th className="p-3">Phòng & RoomSlot (Sparse)</th>
                      <th className="p-3">Khách & Pháp lý BCA</th>
                      <th className="p-3">Trạng thái</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-neutral-200 bg-white">
                    {!preview || filteredRooms.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="p-8 text-center text-neutral-500">
                          {roomFilter === 'ALL'
                            ? 'Chưa có danh sách phòng trong đơn (hãy bấm "Tự động xếp phòng READY" hoặc tải Rooming List trước).'
                            : 'Không có phòng nào khớp bộ lọc đã chọn.'}
                        </td>
                      </tr>
                    ) : (
                      filteredRooms.map((room, idx) => {
                        const candidates = getCandidateOptionsForRoom(room);
                        const selectedInstanceId = draftAssignments[room.bookingRoomId] ?? '';
                        return (
                          <tr key={room.bookingRoomId} className="hover:bg-neutral-50">
                            <td className="p-3 text-center">
                              {room.bookingRoomStatus === 'EXPECTED' ? (
                                <input
                                  type="checkbox"
                                  checked={selectedRoomIds.has(room.bookingRoomId)}
                                  onChange={() => toggleRoomSelect(room.bookingRoomId)}
                                  className="rounded border-neutral-300 text-red-600"
                                />
                              ) : (
                                <CheckCircle2 className="w-4 h-4 text-emerald-600 mx-auto" />
                              )}
                            </td>
                            <td className="p-3">
                              <div className="font-bold text-neutral-900">Phòng #{(preview?.rooms.indexOf(room) ?? idx) + 1}</div>
                              <div className="text-[11px] text-neutral-500">{room.roomTypeName}</div>
                            </td>
                            <td className="p-3">
                              {room.bookingRoomStatus === 'EXPECTED' ? (
                                <select
                                  value={selectedInstanceId}
                                  onChange={(e) =>
                                    setDraftAssignments((prev) => ({
                                      ...prev,
                                      [room.bookingRoomId]: Number(e.target.value),
                                    }))
                                  }
                                  className="w-full px-2.5 py-1.5 rounded-lg border border-neutral-300 bg-white text-xs font-semibold"
                                >
                                  <option value="">-- Chọn phòng vật lý --</option>
                                  {candidates.map((c) => (
                                    <option key={c.roomInstanceId} value={c.roomInstanceId}>
                                      Phòng {c.roomNumber} ({c.currentStatus})
                                      {!room.roomInstanceId && room.suggestedRoomInstanceId === c.roomInstanceId
                                        ? ' • Gợi ý'
                                        : ''}
                                    </option>
                                  ))}
                                </select>
                              ) : (
                                <span className="inline-flex items-center gap-1 font-mono font-bold text-blue-800 bg-blue-50 px-2 py-1 rounded-lg border border-blue-200">
                                  <BedDouble className="w-3.5 h-3.5" />
                                  Phòng {room.roomNumber || '---'}
                                </span>
                              )}
                            </td>
                            <td className="p-3 space-y-1">
                              <div>
                                <span
                                  className={`inline-block px-2 py-0.5 rounded text-[10px] font-bold ${
                                    room.roomInstanceStatus === 'READY'
                                      ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                                      : room.roomInstanceStatus === 'OCCUPIED'
                                        ? 'bg-blue-50 text-blue-700 border border-blue-200'
                                        : 'bg-amber-50 text-amber-800 border border-amber-200'
                                  }`}
                                >
                                  Vật lý: {room.roomInstanceStatus || 'CHƯA GÁN'}
                                </span>
                              </div>
                              <div className="text-[11px]">
                                {room.roomSlotReady ? (
                                  <span className="text-emerald-700 font-medium">RoomSlot: Hợp lệ (Sparse/READY)</span>
                                ) : (
                                  <span className="text-red-600 font-semibold">{room.roomSlotBlockingReason}</span>
                                )}
                              </div>
                            </td>
                            <td className="p-3 space-y-1">
                              <div className="flex items-center justify-between gap-2">
                                <div className="flex items-center gap-1 font-semibold text-neutral-800">
                                  <Users className="w-3.5 h-3.5 text-neutral-400" />
                                  {room.stayGuestsCount} khách
                                  {room.hasForeignGuest && (
                                    <span className="px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 border border-indigo-200 text-[10px] font-bold">
                                      QT (12h)
                                    </span>
                                  )}
                                </div>
                                <button
                                  type="button"
                                  disabled={isAssigning}
                                  onClick={() => void handleOpenInlineGuests(room)}
                                  className={`px-2 py-1 rounded-lg text-[10px] font-bold flex items-center gap-1 cursor-pointer transition-colors ${
                                    room.legalReady
                                      ? 'bg-neutral-100 hover:bg-neutral-200 text-neutral-700 border border-neutral-200'
                                      : 'bg-red-50 hover:bg-red-100 text-red-700 border border-red-200'
                                  }`}
                                >
                                  <UserPlus className="w-3 h-3" />
                                  {room.legalReady ? 'Xem / Sửa' : 'Bổ sung'}
                                </button>
                              </div>
                              {room.guestNames.length > 0 && (
                                <div className="text-[11px] text-neutral-600 truncate max-w-[220px]" title={room.guestNames.join(', ')}>
                                  {room.guestNames.join(', ')}
                                </div>
                              )}
                              {room.legalReady ? (
                                <span className="inline-flex items-center gap-1 text-[10px] font-bold text-emerald-700">
                                  <ShieldCheck className="w-3 h-3" /> Đủ chuẩn BCA
                                </span>
                              ) : (
                                <span className="text-[10px] font-semibold text-red-600 block">
                                  Thiếu: {room.missingLegalFields.join(', ')}
                                </span>
                              )}
                            </td>
                            <td className="p-3">
                              {room.bookingRoomStatus === 'CHECKED_IN' ? (
                                <span className="px-2 py-1 rounded-lg bg-blue-50 text-blue-700 border border-blue-200 font-bold text-[11px]">
                                  Đang ở (IN_HOUSE)
                                </span>
                              ) : room.eligibleForCheckIn ? (
                                <span className="px-2 py-1 rounded-lg bg-emerald-50 text-emerald-700 border border-emerald-200 font-bold text-[11px]">
                                  Sẵn sàng Check-in
                                </span>
                              ) : (
                                <span className="px-2 py-1 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 font-medium text-[11px] inline-block">
                                  {room.ineligibleReason}
                                </span>
                              )}
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
              </div>

              {/* Options */}
              <div className="bg-neutral-50 border border-neutral-200 rounded-xl p-3.5 space-y-2 text-xs">
                <div className="flex flex-wrap gap-4">
                  <label className="inline-flex items-center gap-2 font-semibold text-neutral-700 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={allowPartial}
                      onChange={(e) => setAllowPartial(e.target.checked)}
                      className="rounded border-neutral-300 text-red-600"
                    />
                    Cho phép Check-in từng phần (bỏ qua phòng bẩn/chưa đủ điều kiện)
                  </label>
                  <label className="inline-flex items-center gap-2 font-semibold text-neutral-700 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={enforceLegalCheck}
                      onChange={(e) => setEnforceLegalCheck(e.target.checked)}
                      className="rounded border-neutral-300 text-red-600"
                    />
                    Bắt buộc đủ hồ sơ lưu trú BCA (khuyên dùng)
                  </label>
                </div>

                {isManager && enforceLegalCheck && (
                  <div className="pt-1 space-y-2 border-t border-neutral-200">
                    <label className="inline-flex items-center gap-2 font-semibold text-amber-800 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={allowMissingIdException}
                        onChange={(e) => setAllowMissingIdException(e.target.checked)}
                        className="rounded border-amber-400 text-red-600"
                      />
                      Ngoại lệ Quản lý duyệt thiếu giấy tờ gốc tại quầy (US10 AC2 — chỉ áp dụng công dân VN, hạn bổ sung trước 23:00; khách quốc tế bắt buộc đủ Hộ chiếu trước khi lưu trú)
                    </label>
                    {allowMissingIdException && (
                      <input
                        type="text"
                        value={missingIdExceptionReason}
                        onChange={(e) => setMissingIdExceptionReason(e.target.value)}
                        placeholder="Nhập lý do ngoại lệ (VD: Khách dùng VNeID định danh mức 2 / ảnh chụp đối chiếu)..."
                        className="w-full px-3 py-2 text-xs bg-white border border-amber-300 rounded-xl"
                      />
                    )}
                  </div>
                )}
              </div>
            </>
          )}
        </div>

        {/* Footer */}
        <div className="px-6 py-4 bg-neutral-50 border-t border-neutral-200 flex items-center justify-between gap-3 shrink-0">
          <button
            type="button"
            onClick={onClose}
            className="h-10 px-5 rounded-xl bg-neutral-200 hover:bg-neutral-300 font-bold text-xs text-neutral-700 cursor-pointer"
          >
            Đóng
          </button>
          <button
            type="button"
            disabled={
              isLoading ||
              isCheckingIn ||
              isAssigning ||
              selectedRoomIds.size === 0 ||
              earlyDecisionInvalid ||
              Boolean(preview?.lockCheckin && !(isManager && overrideLockCheckin && lockOverrideReason.trim()))
            }
            onClick={handleConfirmCheckIn}
            className="h-10 px-5 rounded-xl bg-red-600 hover:bg-red-700 text-white font-bold text-xs uppercase tracking-wider flex items-center gap-2 cursor-pointer disabled:opacity-40 shadow-sm"
          >
            <KeyRound className="w-4 h-4" />
            {isCheckingIn
              ? 'Đang xử lý Check-in...'
              : `Xác nhận Check-in (${selectedRoomIds.size} phòng)`}
          </button>
        </div>
      </div>

      {guestEditTarget && preview?.hotelId && (
        <StayGuestsModal
          isOpen={true}
          onClose={() => setGuestEditTarget(null)}
          bookingRoomId={guestEditTarget.bookingRoomId}
          autoEditIncomplete={true}
          hotelId={preview.hotelId}
          bookingId={preview.bookingId}
          roomId={guestEditTarget.roomId}
          roomNumber={guestEditTarget.roomNumber}
          leadGuestName={guestEditTarget.leadGuestName}
          defaultCheckInTime={preview.checkInDate ? `${preview.checkInDate}T14:00` : undefined}
          defaultExpectedCheckOutTime={preview.checkOutDate ? `${preview.checkOutDate}T12:00` : undefined}
          onGuestsChanged={() => void fetchPreview()}
        />
      )}
    </div>,
    document.body
  );
};
