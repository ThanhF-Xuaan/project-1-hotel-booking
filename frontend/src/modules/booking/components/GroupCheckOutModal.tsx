import React, { useEffect, useMemo, useState } from 'react';
import { createPortal } from 'react-dom';
import {
  AlertTriangle,
  BedDouble,
  CheckCircle2,
  Clock,
  DollarSign,
  ExternalLink,
  LogOut,
  RefreshCw,
  ShieldAlert,
  Users,
  X,
} from 'lucide-react';
import { groupBookingService } from '../services/groupBooking.service';
import { bookingService } from '../services/booking.service';
import type {
  GroupCheckOutPreviewResponse,
  GroupCheckOutResultResponse,
} from '../types/groupBooking.types';
import { CheckoutSettlementModal } from './CheckoutSettlementModal';
import { MasterFolioModal } from '../../finance/components/MasterFolioModal';

export interface GroupCheckOutModalProps {
  isOpen: boolean;
  onClose: () => void;
  contractId?: number;
  bookingId?: number;
  onSuccess?: () => void | Promise<void>;
}

export const GroupCheckOutModal: React.FC<GroupCheckOutModalProps> = (props) =>
  props.isOpen ? (
    <GroupCheckOutModalContent
      key={`co:${props.contractId ?? 'none'}:${props.bookingId ?? 'none'}`}
      {...props}
    />
  ) : null;

const GroupCheckOutModalContent: React.FC<GroupCheckOutModalProps> = ({
  onClose,
  contractId,
  bookingId,
  onSuccess,
}) => {
  const [preview, setPreview] = useState<GroupCheckOutPreviewResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isCheckingOut, setIsCheckingOut] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [refreshError, setRefreshError] = useState<string | null>(null);
  const [result, setResult] = useState<GroupCheckOutResultResponse | null>(null);

  const [selectedRoomIds, setSelectedRoomIds] = useState<Set<number>>(new Set());
  const [allowPartial, setAllowPartial] = useState(true);
  const [lateCheckoutDecision, setLateCheckoutDecision] = useState<'NONE' | 'APPLY' | 'WAIVE'>('NONE');
  const [surchargeRoutingTarget, setSurchargeRoutingTarget] = useState<'MASTER' | 'SUB_FOLIO'>(
    contractId ? 'MASTER' : 'SUB_FOLIO'
  );
  const [waiveReason, setWaiveReason] = useState('');
  const [settlementRoomId, setSettlementRoomId] = useState<number | null>(null);
  const [isMasterFolioOpen, setIsMasterFolioOpen] = useState(false);

  const applyPreviewData = (data: GroupCheckOutPreviewResponse) => {
    setPreview(data);
    const nextSelected = new Set<number>();
    data.rooms.forEach((r) => {
      if (r.bookingRoomStatus === 'CHECKED_IN') {
        nextSelected.add(r.bookingRoomId);
      }
    });
    setSelectedRoomIds(nextSelected);
  };

  const fetchPreview = async (options?: { treatFailureAsRefreshNotice?: boolean }) => {
    setIsLoading(true);
    setRefreshError(null);
    if (!options?.treatFailureAsRefreshNotice) {
      setError(null);
    }
    try {
      const res = contractId
        ? await groupBookingService.previewCheckOut(contractId)
        : await bookingService.previewBatchCheckOut(bookingId!);
      if (res.result) {
        applyPreviewData(res.result);
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể tải thông tin chuẩn bị Check-out toàn đoàn.';
      if (options?.treatFailureAsRefreshNotice) {
        setRefreshError(
          `Đã ghi nhận kết quả Check-out, nhưng không thể tự động làm mới danh sách phòng (${msg}). Vui lòng bấm "Làm mới".`
        );
      } else {
        setError(msg);
      }
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const res = contractId
          ? await groupBookingService.previewCheckOut(contractId)
          : await bookingService.previewBatchCheckOut(bookingId!);
        if (!cancelled && res.result) {
          applyPreviewData(res.result);
        }
      } catch (err: unknown) {
        if (!cancelled) {
          const msg =
            (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
            'Không thể tải thông tin chuẩn bị Check-out toàn đoàn.';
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

  const toggleRoomSelect = (bookingRoomId: number) => {
    setSelectedRoomIds((prev) => {
      const next = new Set(prev);
      if (next.has(bookingRoomId)) next.delete(bookingRoomId);
      else next.add(bookingRoomId);
      return next;
    });
  };

  const formatVnd = (amount?: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  const lateSummary = preview?.lateCheckoutSummary;
  const needsLateDecision = Boolean(lateSummary?.applicable);
  const lateDecisionInvalid =
    needsLateDecision &&
    (lateCheckoutDecision === 'NONE' || (lateCheckoutDecision === 'WAIVE' && !waiveReason.trim()));

  const checkedInRooms = useMemo(
    () => (preview?.rooms || []).filter((r) => r.bookingRoomStatus === 'CHECKED_IN'),
    [preview]
  );

  const allCheckedInSelected =
    checkedInRooms.length > 0 && checkedInRooms.every((r) => selectedRoomIds.has(r.bookingRoomId));

  const toggleAllRooms = () => {
    if (allCheckedInSelected) {
      setSelectedRoomIds(new Set());
    } else {
      setSelectedRoomIds(new Set(checkedInRooms.map((r) => r.bookingRoomId)));
    }
  };

  const totalSubFolioDebt = useMemo(
    () =>
      (preview?.rooms || []).reduce(
        (sum, r) =>
          r.bookingRoomStatus === 'CHECKED_IN' ? sum + (r.personalSubFolioBalance || 0) : sum,
        0
      ),
    [preview]
  );

  const selectedDebtRoomsCount = useMemo(() => {
    if (!preview) return 0;
    return preview.rooms.filter(
      (r) =>
        selectedRoomIds.has(r.bookingRoomId) &&
        r.bookingRoomStatus === 'CHECKED_IN' &&
        (r.personalSubFolioBalance || 0) > 0
    ).length;
  }, [preview, selectedRoomIds]);

  const handleConfirmCheckOut = async () => {
    if (!preview) return;
    setIsCheckingOut(true);
    setError(null);
    setRefreshError(null);
    setResult(null);
    try {
      const targetIds = Array.from(selectedRoomIds);
      const payload = {
        bookingRoomIds: targetIds,
        allowPartial,
        lateCheckoutDecision: needsLateDecision ? lateCheckoutDecision : 'NONE',
        surchargeRoutingTarget:
          needsLateDecision && lateCheckoutDecision === 'APPLY' ? surchargeRoutingTarget : undefined,
        waiveReason:
          needsLateDecision && lateCheckoutDecision === 'WAIVE' ? waiveReason.trim() : undefined,
      };
      const res = contractId
        ? await groupBookingService.checkOutGroup(contractId, payload)
        : await bookingService.batchCheckOut(bookingId!, payload);
      if (res.result) {
        setResult(res.result);
        await fetchPreview({ treatFailureAsRefreshNotice: true });
        if (onSuccess) {
          try {
            await onSuccess();
          } catch (refreshErr: unknown) {
            const rMsg =
              (refreshErr as { response?: { data?: { message?: string } } })?.response?.data?.message ||
              'Vui lòng bấm Làm mới để đồng bộ dữ liệu hợp đồng.';
            setRefreshError(`Đã ghi nhận Check-out, nhưng làm mới màn hình cha gặp lỗi (${rMsg}).`);
          }
        }
      }
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Check-out thất bại. Vui lòng kiểm tra lại công nợ Sub-Folio của các phòng.';
      setError(msg);
    } finally {
      setIsCheckingOut(false);
    }
  };

  return createPortal(
    <>
      <div className="fixed inset-0 z-[9999] flex items-center justify-center bg-black/60 backdrop-blur-xs p-3 sm:p-4">
      <div className="w-full max-w-6xl max-h-[92vh] bg-white rounded-2xl shadow-2xl border border-neutral-200 flex flex-col overflow-hidden">
        {/* Header */}
        <div className="bg-neutral-900 text-white px-6 py-4 flex items-center justify-between border-b border-neutral-800 shrink-0">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-red-600 text-white flex items-center justify-center shadow-sm">
              <LogOut className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-black uppercase tracking-wide">
                {contractId ? 'Check-out Toàn Đoàn (Bulk Check-out)' : 'Check-out Hàng Loạt'}
              </h2>
              <p className="text-xs text-neutral-400 mt-0.5">
                {preview?.contractNumber
                  ? `${preview.contractNumber} • ${preview.groupName || ''} • ${preview.checkInDate || ''} → ${preview.checkOutDate || ''}`
                  : preview?.bookingNumber
                    ? `Đơn ${preview.bookingNumber} • ${preview.checkInDate || ''} → ${preview.checkOutDate || ''}`
                    : 'Đang tải thông tin lưu trú...'}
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
              Đang đối soát công nợ Sub-Folio, Master Folio và kiểm tra phụ thu Trả phòng muộn...
            </div>
          ) : (
            <>
              {error && (
                <div className="p-3.5 rounded-xl bg-red-50 border border-red-200 text-red-700 text-xs font-semibold flex items-start gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-red-600" />
                  <span>{error}</span>
                </div>
              )}

              {refreshError && (
                <div className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-amber-900 text-xs font-semibold flex items-start gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-600" />
                  <span>{refreshError}</span>
                </div>
              )}

              {result && (
                <div
                  className={`p-4 rounded-xl border space-y-2 text-xs ${
                    result.succeededCount === 0 && result.failedCount > 0
                      ? 'bg-amber-50 border-amber-300 text-amber-950'
                      : result.failedCount > 0
                        ? 'bg-amber-50/70 border-amber-200 text-amber-950'
                        : 'bg-emerald-50 border-emerald-200 text-emerald-900'
                  }`}
                >
                  <div className="font-bold flex items-center gap-2">
                    {result.succeededCount === 0 && result.failedCount > 0 ? (
                      <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
                    ) : (
                      <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                    )}
                    <span>
                      {result.succeededCount === 0 && result.failedCount > 0
                        ? `Chưa thể Check-out (${result.succeededCount}/${result.requestedCount} phòng) — vui lòng xử lý công nợ bên dưới.`
                        : `Đã Check-out thành công ${result.succeededCount}/${result.requestedCount} phòng.`}
                      {result.surchargeActionApplied === 'APPLIED' &&
                        ` Đã ghi phụ thu Trả phòng muộn: ${formatVnd(result.totalSurchargeAdded)} (${
                          result.surchargeRoutingTarget === 'MASTER' ? 'Master Folio' : 'Sub-Folio'
                        }).`}
                      {result.surchargeActionApplied === 'WAIVED' &&
                        ' Đã miễn phụ thu Trả phòng muộn và ghi log kiểm toán.'}
                    </span>
                  </div>
                  {result.failedCount > 0 && (
                    <ul className="list-disc pl-5 text-amber-900 space-y-0.5">
                      {result.outcomes
                        .filter((o) => !o.success)
                        .map((o) => (
                          <li key={o.bookingRoomId}>
                            {o.roomNumber}: {o.message}
                          </li>
                        ))}
                    </ul>
                  )}
                </div>
              )}

              {/* Banner Cảnh báo Trả phòng muộn (LATE_CHECKOUT) */}
              {lateSummary?.applicable && (
                <div className="p-4 rounded-xl bg-amber-50 border border-amber-300 text-amber-950 space-y-3 text-xs">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="flex items-start gap-2.5">
                      <Clock className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
                      <div>
                        <div className="font-black uppercase text-amber-900">
                          Cảnh báo Trả phòng muộn (Late Check-out) • {lateSummary.affectedRoomsCount} phòng đang ở quá giờ chuẩn
                        </div>
                        <p className="text-amber-800 mt-0.5">
                          Giờ trả phòng quy chuẩn: <strong>{lateSummary.standardCheckOutTime || '12:00'}</strong>
                          {lateSummary.timeDifferenceMinutes
                            ? ` (Muộn ~${Math.round((lateSummary.timeDifferenceMinutes / 60) * 10) / 10} giờ)`
                            : ''}
                          {lateSummary.policyRule ? ` • ${lateSummary.policyRule}` : ''}
                        </p>
                        {lateSummary.conflictRoomsCount > 0 && (
                          <p className="mt-1 text-red-700 font-bold flex items-center gap-1">
                            <ShieldAlert className="w-4 h-4 shrink-0" />
                            Cảnh báo Turnover: Có {lateSummary.conflictRoomsCount} phòng đang có khách kế tiếp đặt trong ngày!
                          </p>
                        )}
                      </div>
                    </div>
                    <div className="bg-white/90 border border-amber-200 rounded-xl px-3 py-2 text-right">
                      <div className="text-[11px] text-neutral-500">Tổng dự kiến toàn đoàn (đã gồm Phí DV & VAT)</div>
                      <div className="text-sm font-black text-red-600">
                        {formatVnd(lateSummary.totalEstimatedWithTax)}
                      </div>
                      <div className="text-[10px] text-neutral-500">
                        Chưa thuế: {formatVnd(lateSummary.totalEstimatedSubtotal)}
                      </div>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-4 pt-2 border-t border-amber-200">
                    <label className="inline-flex items-center gap-2 font-bold cursor-pointer">
                      <input
                        type="radio"
                        name="lateCheckoutDecision"
                        checked={lateCheckoutDecision === 'APPLY'}
                        onChange={() => setLateCheckoutDecision('APPLY')}
                        className="text-red-600"
                      />
                      Áp dụng phụ thu trả phòng muộn
                    </label>
                    <label className="inline-flex items-center gap-2 font-bold cursor-pointer">
                      <input
                        type="radio"
                        name="lateCheckoutDecision"
                        checked={lateCheckoutDecision === 'WAIVE'}
                        onChange={() => setLateCheckoutDecision('WAIVE')}
                        className="text-red-600"
                      />
                      Miễn phụ thu (Waive theo hợp đồng / VIP)
                    </label>
                  </div>

                  {lateCheckoutDecision === 'APPLY' && (
                    <div className="flex flex-wrap items-center gap-4 bg-white border border-amber-200 rounded-xl p-2.5">
                      <span className="font-bold text-neutral-700">Đích thanh toán phụ thu:</span>
                      {contractId && (
                        <label className="inline-flex items-center gap-1.5 font-semibold text-neutral-800 cursor-pointer">
                          <input
                            type="radio"
                            name="lateRoutingTarget"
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
                          name="lateRoutingTarget"
                          checked={surchargeRoutingTarget === 'SUB_FOLIO'}
                          onChange={() => setSurchargeRoutingTarget('SUB_FOLIO')}
                          className="text-red-600"
                        />
                        Sub-Folio từng phòng (Khách tự thanh toán trước khi trả phòng)
                      </label>
                    </div>
                  )}

                  {lateCheckoutDecision === 'WAIVE' && (
                    <input
                      type="text"
                      value={waiveReason}
                      onChange={(e) => setWaiveReason(e.target.value)}
                      placeholder="Nhập lý do miễn phụ thu trả phòng muộn (VD: Hợp đồng đoàn bao gồm Late Check-out 15:00)..."
                      className="w-full px-3 py-2 text-xs bg-white border border-amber-300 rounded-xl"
                    />
                  )}
                </div>
              )}

              {/* Summary Bar */}
              {preview && (
                <div className="flex flex-wrap items-center justify-between gap-3 bg-neutral-50 border border-neutral-200 rounded-xl p-3.5 text-xs">
                  <div className="flex flex-wrap items-center gap-4">
                    <span>
                      Tổng phòng: <strong>{preview.totalRooms}</strong>
                    </span>
                    <span className="text-blue-700">
                      Đang ở (IN_HOUSE): <strong>{preview.checkedInRooms}</strong>
                    </span>
                    <span className="text-emerald-700">
                      Đã trả phòng: <strong>{preview.checkedOutRooms}</strong>
                    </span>
                    {totalSubFolioDebt > 0 && (
                      <span className="text-amber-800">
                        Tổng nợ lẻ Sub-Folio: <strong>{formatVnd(totalSubFolioDebt)}</strong>
                      </span>
                    )}
                    {preview.masterFolioBalance !== undefined && preview.masterFolioBalance !== null && (
                      <span className="text-neutral-700 inline-flex items-center gap-2">
                        <span>
                          Công nợ Master Folio:{' '}
                          <strong className="text-red-600">{formatVnd(preview.masterFolioBalance)}</strong>
                        </span>
                        {contractId && (
                          <button
                            type="button"
                            onClick={() => setIsMasterFolioOpen(true)}
                            className="px-2 py-1 rounded-lg bg-white hover:bg-neutral-100 text-neutral-800 border border-neutral-300 text-[11px] font-bold inline-flex items-center gap-1 cursor-pointer whitespace-nowrap"
                          >
                            <ExternalLink className="w-3 h-3 text-red-600" />
                            Mở Master Folio
                          </button>
                        )}
                      </span>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => void fetchPreview()}
                    className="px-3 py-1.5 rounded-xl bg-white border border-neutral-200 hover:bg-neutral-100 text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    Làm mới
                  </button>
                </div>
              )}

              {/* Rooms Table */}
              <div className="border border-neutral-200 rounded-xl overflow-x-auto">
                <table className="w-full text-xs text-left">
                  <thead className="bg-neutral-900 text-white uppercase text-[11px]">
                    <tr>
                      <th className="p-3 w-12 text-center">
                        <div className="flex flex-col items-center gap-1">
                          <input
                            type="checkbox"
                            aria-label="Chọn tất cả phòng đang ở"
                            checked={allCheckedInSelected}
                            disabled={checkedInRooms.length === 0}
                            onChange={toggleAllRooms}
                            className="rounded border-neutral-300 text-red-600 cursor-pointer"
                          />
                        </div>
                      </th>
                      <th className="p-3">Phòng</th>
                      <th className="p-3">Khách lưu trú</th>
                      <th className="p-3">Công nợ cá nhân (Sub-Folio)</th>
                      <th className="p-3">Lịch kế tiếp / Phụ thu</th>
                      <th className="p-3">Trạng thái</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-neutral-200 bg-white">
                    {!preview || preview.rooms.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="p-8 text-center text-neutral-500">
                          Không có dữ liệu phòng trong đơn.
                        </td>
                      </tr>
                    ) : (
                      preview.rooms.map((room, idx) => (
                        <tr key={room.bookingRoomId} className="hover:bg-neutral-50">
                          <td className="p-3 text-center">
                            {room.bookingRoomStatus === 'CHECKED_IN' ? (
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
                            <div className="font-bold text-neutral-900 flex items-center gap-1">
                              <BedDouble className="w-3.5 h-3.5 text-neutral-500" />
                              {room.roomNumber ? `Phòng ${room.roomNumber}` : `Phòng #${idx + 1}`}
                            </div>
                            <div className="text-[11px] text-neutral-500">{room.roomTypeName}</div>
                          </td>
                          <td className="p-3">
                            <div className="flex items-center gap-1 text-neutral-700 font-medium">
                              <Users className="w-3.5 h-3.5 text-neutral-400" />
                              {room.guestNames.length > 0 ? room.guestNames.join(', ') : '---'}
                            </div>
                          </td>
                          <td className="p-3">
                            {(room.personalSubFolioBalance || 0) > 0 ? (
                              <div className="flex items-center gap-2">
                                <span className="font-bold text-red-600">
                                  {formatVnd(room.personalSubFolioBalance)}
                                </span>
                                <button
                                  type="button"
                                  onClick={() => setSettlementRoomId(room.bookingRoomId)}
                                  className="px-2 py-1 rounded-lg bg-red-50 hover:bg-red-100 text-red-700 border border-red-200 text-[10px] font-bold flex items-center gap-1 cursor-pointer"
                                >
                                  <DollarSign className="w-3 h-3" />
                                  Thu nợ lẻ
                                </button>
                              </div>
                            ) : (
                              <span className="text-emerald-700 font-semibold">0 đ (Sạch nợ cá nhân)</span>
                            )}
                            {room.coveredByMasterAmount > 0 && (
                              <div className="text-[10px] text-neutral-500 mt-0.5">
                                Master Folio bảo lãnh: {formatVnd(room.coveredByMasterAmount)}
                              </div>
                            )}
                          </td>
                          <td className="p-3 space-y-1">
                            {room.nextArrivalConflict ? (
                              <span className="inline-block px-2 py-0.5 rounded bg-red-50 text-red-700 border border-red-200 text-[10px] font-bold">
                                {room.nextArrivalInfo}
                              </span>
                            ) : (
                              <span className="text-[11px] text-neutral-500">Không vướng khách sau</span>
                            )}
                            {room.lateCheckoutProposal?.applicable && (
                              <div className="text-[10px] text-amber-800 font-semibold">
                                Dự kiến trả muộn: {formatVnd(room.lateCheckoutProposal.suggestedAmount)} (chưa gồm Phí DV &amp; VAT)
                              </div>
                            )}
                          </td>
                          <td className="p-3">
                            {room.bookingRoomStatus === 'CHECKED_OUT' ? (
                              <span className="px-2 py-1 rounded-lg bg-emerald-50 text-emerald-700 border border-emerald-200 font-bold text-[11px]">
                                Đã trả phòng
                              </span>
                            ) : room.eligibleForCheckOut ? (
                              <span className="px-2 py-1 rounded-lg bg-blue-50 text-blue-700 border border-blue-200 font-bold text-[11px]">
                                Sẵn sàng Check-out
                              </span>
                            ) : (
                              <span className="px-2 py-1 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 font-medium text-[11px] inline-block">
                                {room.ineligibleReason}
                              </span>
                            )}
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>

              <div className="bg-neutral-50 border border-neutral-200 rounded-xl p-3.5 text-xs flex flex-wrap items-center justify-between gap-2">
                <label className="inline-flex items-center gap-2 font-semibold text-neutral-700 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={allowPartial}
                    onChange={(e) => setAllowPartial(e.target.checked)}
                    className="rounded border-neutral-300 text-red-600"
                  />
                  Cho phép Check-out từng phần (bỏ qua phòng còn nợ cá nhân Sub-Folio)
                </label>
                {selectedDebtRoomsCount > 0 && (
                  <span className="text-amber-700 font-semibold">
                    Có {selectedDebtRoomsCount} phòng đang chọn còn dư nợ cá nhân tại Sub-Folio.
                  </span>
                )}
                {contractId && (
                  <p className="w-full text-[11px] text-neutral-500 pt-1 border-t border-neutral-200/70">
                    Lưu ý Check-out sớm/từng phần: Phòng trả sớm sẽ giải phóng lịch đêm còn lại (<code>&gt; hôm nay</code>) về <code>READY</code> nhưng giá trị hợp đồng cam kết trên Master Folio giữ nguyên (điều chỉnh riêng nếu có thỏa thuận giảm trừ).
                  </p>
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
            disabled={isLoading || isCheckingOut || selectedRoomIds.size === 0 || lateDecisionInvalid}
            onClick={handleConfirmCheckOut}
            className="h-10 px-5 rounded-xl bg-red-600 hover:bg-red-700 text-white font-bold text-xs uppercase tracking-wider flex items-center gap-2 cursor-pointer disabled:opacity-40 shadow-sm"
          >
            <LogOut className="w-4 h-4" />
            {isCheckingOut
              ? 'Đang xử lý Check-out...'
              : `Xác nhận Check-out (${selectedRoomIds.size} phòng)`}
          </button>
        </div>
      </div>

      <CheckoutSettlementModal
        isOpen={settlementRoomId !== null}
        onClose={() => {
          setSettlementRoomId(null);
          void fetchPreview();
        }}
        bookingRoomId={settlementRoomId}
        onCheckOutSuccess={() => {
          setSettlementRoomId(null);
          void fetchPreview();
        }}
      />
      </div>

      {contractId && isMasterFolioOpen && (
        <div className="relative z-[10000]">
          <MasterFolioModal
            isOpen={isMasterFolioOpen}
            onClose={() => {
              setIsMasterFolioOpen(false);
              void fetchPreview();
            }}
            contractId={contractId}
          />
        </div>
      )}
    </>,
    document.body
  );
};
