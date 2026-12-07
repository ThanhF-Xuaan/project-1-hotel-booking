import React, { useState, useEffect } from 'react';
import { AlertTriangle, Ban, Building2, CreditCard } from 'lucide-react';
import Modal from '../../../core/components/ui/Modal';
import Button from '../../../core/components/ui/Button';
import Input from '../../../core/components/ui/Input';
import Select from '../../../core/components/ui/Select';
import { groupBookingService } from '../services/groupBooking.service';
import type {
  GroupContractCancelPreviewResponse,
  GroupContractCancelRequest,
  GroupContractResponse,
} from '../types/groupBooking.types';

export interface CancelGroupContractModalProps {
  isOpen: boolean;
  onClose: () => void;
  target: {
    contractId: number;
    contractNumber: string;
    companyName?: string;
    groupName?: string;
  } | null;
  onSuccess: (response: GroupContractResponse) => void;
}

const COMMON_REASONS = [
  'Doanh nghiệp thay đổi kế hoạch công tác / sự kiện đột xuất',
  'Không thu xếp đủ kinh phí đoàn',
  'Lý do bất khả kháng (Thiên tai / Dịch bệnh / Thời tiết)',
  'Thỏa thuận hủy hợp đồng giữa hai bên bằng văn bản',
  'Lý do khác (Nhập chi tiết bên dưới)',
];

export const CancelGroupContractModal: React.FC<CancelGroupContractModalProps> = ({
  isOpen,
  onClose,
  target,
  onSuccess,
}) => {
  const [preview, setPreview] = useState<GroupContractCancelPreviewResponse | null>(null);
  const [isLoadingPreview, setIsLoadingPreview] = useState(false);
  const [previewError, setPreviewError] = useState<string | null>(null);

  // Form states
  const [selectedReasonOption, setSelectedReasonOption] = useState<string>(COMMON_REASONS[0]);
  const [customReasonDetail, setCustomReasonDetail] = useState('');
  const [bankAccountNumber, setBankAccountNumber] = useState('');
  const [bankName, setBankName] = useState('');
  const [accountHolderName, setAccountHolderName] = useState('');

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen || !target) {
      return;
    }

    let cancelled = false;
    const fetchPreview = async () => {
      await Promise.resolve();
      if (cancelled) return;
      setSelectedReasonOption(COMMON_REASONS[0]);
      setCustomReasonDetail('');
      setBankName('');
      setBankAccountNumber('');
      setAccountHolderName('');
      setIsLoadingPreview(true);
      setPreview(null);
      setPreviewError(null);
      setSubmitError(null);
      try {
        if (!target.contractId) {
          setPreviewError('Thiếu mã định danh hợp đồng để tính toán chi phí hủy.');
          return;
        }
        const res = await groupBookingService.previewCancelContract(target.contractId);
        if (cancelled) return;
        if (res.result) {
          setPreview(res.result);
        } else {
          setPreviewError('Không thể lấy thông tin tính toán hoàn hủy từ máy chủ.');
        }
      } catch (err: unknown) {
        if (cancelled) return;
        console.error('Lỗi khi tính toán phí hủy hợp đồng đoàn:', err);
        const errorMsg =
          (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
          'Không thể tính toán chi phí hủy hợp đồng. Vui lòng kiểm tra lại trạng thái hợp đồng.';
        setPreviewError(errorMsg);
      } finally {
        if (!cancelled) {
          setIsLoadingPreview(false);
        }
      }
    };

    void fetchPreview();
    return () => {
      cancelled = true;
    };
  }, [isOpen, target]);

  if (!target) return null;

  const formatVND = (amount?: number) =>
    new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount || 0);

  const title = `Hủy hợp đồng khách đoàn ${target.contractNumber}`;

  const finalReason =
    selectedReasonOption === COMMON_REASONS[COMMON_REASONS.length - 1]
      ? customReasonDetail.trim()
      : customReasonDetail.trim()
      ? `${selectedReasonOption} - ${customReasonDetail.trim()}`
      : selectedReasonOption;

  const lockedAccountHolderName = (
    preview?.companyName ||
    target.companyName ||
    target.groupName ||
    ''
  ).trim();
  const effectiveAccountHolderName = lockedAccountHolderName || accountHolderName;
  const isAccountHolderLocked = Boolean(lockedAccountHolderName);

  const handleConfirmCancel = async () => {
    if (!finalReason) {
      setSubmitError('Vui lòng chọn hoặc nhập lý do hủy hợp đồng.');
      return;
    }

    if (preview && preview.refundAmount > 0) {
      if (!bankAccountNumber.trim() || !bankName.trim() || !effectiveAccountHolderName.trim()) {
        setSubmitError('Hợp đồng có phát sinh hoàn cọc. Vui lòng cung cấp đầy đủ thông tin tài khoản ngân hàng thụ hưởng.');
        return;
      }
    }

    setIsSubmitting(true);
    setSubmitError(null);

    const payload: GroupContractCancelRequest = {
      cancellationReason: finalReason,
      reason: finalReason,
      bankAccountNumber: bankAccountNumber.trim() || undefined,
      bankName: bankName.trim() || undefined,
      accountHolderName: effectiveAccountHolderName.trim() || undefined,
    };

    try {
      if (!target.contractId) {
        setSubmitError('Thiếu mã định danh hợp đồng để xác nhận hủy.');
        return;
      }
      const res = await groupBookingService.cancel(target.contractId, payload);

      if (res.result) {
        onSuccess(res.result);
        onClose();
      } else {
        setSubmitError('Không nhận được phản hồi xác nhận từ hệ thống.');
      }
    } catch (err: unknown) {
      console.error('Lỗi thực hiện hủy hợp đồng:', err);
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Hủy hợp đồng không thành công. Vui lòng kiểm tra lại điều kiện hợp đồng.';
      setSubmitError(errorMsg);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={title} maxWidth="lg">
      <div className="space-y-4 text-sm">
        {/* Loading Preview */}
        {isLoadingPreview && (
          <div className="p-8 text-center text-neutral-500">
            <div className="inline-block animate-spin w-6 h-6 border-2 border-red-600 border-t-transparent rounded-full mb-2" />
            <p className="text-xs">Đang đối chiếu chính sách hủy hợp đồng đoàn và tính toán bậc thang phạt cọc...</p>
          </div>
        )}

        {/* Preview Error */}
        {previewError && (
          <div className="p-4 bg-red-50 border border-red-200 rounded-xl flex items-start gap-3 text-red-700 text-xs">
            <AlertTriangle className="w-5 h-5 shrink-0 text-red-600 mt-0.5" />
            <div>
              <p className="font-semibold text-sm">Không thể thực hiện hủy hợp đồng</p>
              <p className="mt-1">{previewError}</p>
            </div>
          </div>
        )}

        {/* Calculation Summary Card */}
        {preview && !isLoadingPreview && (
          <>
            <div className="bg-neutral-50 border border-neutral-200 rounded-xl p-4 space-y-3">
              <div className="flex items-center justify-between pb-2 border-b border-neutral-200">
                <span className="text-xs font-semibold text-neutral-600 uppercase tracking-wider flex items-center gap-1.5">
                  <Building2 className="w-4 h-4 text-neutral-500" />
                  <span>Bậc thang phạt cọc áp dụng (SRS D.428):</span>
                </span>
                <span className="font-bold text-xs px-2.5 py-1 bg-red-100 text-red-800 rounded-md border border-red-200">
                  Phạt {preview.penaltyRatePercentage}% tiền cọc
                </span>
              </div>

              {preview.policyTierDescription && (
                <div className="text-xs text-neutral-700 bg-white p-2.5 rounded-lg border border-neutral-200 leading-relaxed">
                  <span className="font-semibold text-neutral-900">Quy định hợp đồng: </span>
                  {preview.policyTierDescription}
                </div>
              )}

              {/* Scope notice */}
              <div className="text-xs text-neutral-600 flex items-center justify-between">
                <span>Số ngày tới Check-in:</span>
                <span className="font-bold text-neutral-900">
                  {preview.daysUntilCheckIn} ngày ({preview.checkInDate})
                </span>
              </div>

              {/* Financial Table */}
              <div className="space-y-1.5 pt-2 border-t border-neutral-200 text-xs">
                <div className="flex justify-between items-center text-neutral-600">
                  <span>Tổng giá trị hợp đồng (Total Contract Value):</span>
                  <span className="font-medium text-neutral-800">{formatVND(preview.totalContractValue)}</span>
                </div>

                <div className="flex justify-between items-center text-neutral-600">
                  <span>Tiền đặt cọc doanh nghiệp đã nộp:</span>
                  <span className="font-semibold text-neutral-900">{formatVND(preview.depositPaidAmount)}</span>
                </div>

                <div className="flex justify-between items-center text-red-600 font-semibold">
                  <span>Số tiền cọc bị tịch thu phạt ({preview.penaltyRatePercentage}% cọc):</span>
                  <span>- {formatVND(preview.penaltyAmount)}</span>
                </div>

                <div className="flex justify-between items-center pt-2 border-t border-dashed border-neutral-300 font-bold text-sm">
                  <span className={preview.refundAmount > 0 ? 'text-emerald-700' : 'text-neutral-700'}>
                    Số tiền hoàn lại doanh nghiệp:
                  </span>
                  <span className={preview.refundAmount > 0 ? 'text-emerald-700 text-base' : 'text-neutral-900'}>
                    {formatVND(preview.refundAmount)}
                  </span>
                </div>
              </div>

              {/* Legal Note */}
              <div className="text-[11px] text-neutral-500 bg-amber-50/80 border border-amber-200 p-2.5 rounded-lg space-y-1">
                <div className="font-semibold text-amber-900 flex items-center gap-1">
                  <Ban className="w-3.5 h-3.5 text-amber-700" />
                  <span>Cơ sở pháp lý & Ràng buộc toàn vẹn:</span>
                </div>
                <p>
                  • Tiền đặt cọc được xử lý theo <strong>Điều 328 Bộ luật Dân sự 2015</strong> và Điều khoản hợp đồng đoàn.
                </p>
                <p>
                  • Toàn bộ Quỹ phòng (Room Blocks) sẽ được giải phóng ngay lập tức về kho phòng mở (Public Inventory).
                </p>
                <p>
                  • Toàn bộ hồ sơ khách đoàn trong danh sách tạm trú BCA sẽ tự động bị rút khỏi hàng đợi khai báo (Nghị định 144/2021/NĐ-CP).
                </p>
              </div>
            </div>

            {/* Form Input Section */}
            <div className="space-y-3 pt-1">
              <div>
                <label className="block text-xs font-semibold text-neutral-700 mb-1">
                  Lý do hủy hợp đồng khách đoàn <span className="text-red-500">*</span>
                </label>
                <Select<string>
                  value={selectedReasonOption}
                  onChange={(val) => setSelectedReasonOption(val)}
                  options={COMMON_REASONS.map((r) => ({ value: r, label: r }))}
                  size="sm"
                />
              </div>

              {selectedReasonOption === COMMON_REASONS[COMMON_REASONS.length - 1] && (
                <div>
                  <label className="block text-xs font-semibold text-neutral-700 mb-1">
                    Chi tiết lý do <span className="text-red-500">*</span>
                  </label>
                  <textarea
                    rows={2}
                    value={customReasonDetail}
                    onChange={(e) => setCustomReasonDetail(e.target.value)}
                    placeholder="Nhập chi tiết lý do hủy hợp đồng đoàn..."
                    className="w-full p-2.5 border border-neutral-300 rounded-xl text-xs focus:ring-2 focus:ring-red-500 focus:outline-none"
                  />
                </div>
              )}

              {/* Refund Bank Info */}
              {preview.refundAmount > 0 && (
                <div className="bg-emerald-50/70 border border-emerald-200 rounded-xl p-3.5 space-y-2.5">
                  <div className="flex items-center gap-2 text-emerald-800 font-bold text-xs">
                    <CreditCard className="w-4 h-4 text-emerald-600" />
                    <span>Thông tin tài khoản nhận hoàn cọc của Doanh nghiệp</span>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <div>
                      <Input
                        label="Tên ngân hàng"
                        placeholder="VD: Vietcombank, Techcombank..."
                        value={bankName}
                        onChange={(e) => setBankName(e.target.value)}
                        required
                        className="text-xs h-9"
                      />
                    </div>
                    <div>
                      <Input
                        label="Số tài khoản doanh nghiệp"
                        placeholder="VD: 0011001234567"
                        value={bankAccountNumber}
                        onChange={(e) => setBankAccountNumber(e.target.value)}
                        required
                        className="text-xs h-9"
                      />
                    </div>
                    <div className="sm:col-span-2">
                      <Input
                        label="Tên chủ tài khoản thụ hưởng (Doanh nghiệp / Đoàn)"
                        placeholder="VD: CONG TY TNHH ABC"
                        value={effectiveAccountHolderName}
                        onChange={(e) => setAccountHolderName(e.target.value.toUpperCase())}
                        disabled={isAccountHolderLocked}
                        required
                        className="text-xs h-9 font-bold disabled:bg-neutral-100 disabled:text-neutral-700 disabled:border-neutral-300"
                      />
                      {isAccountHolderLocked && (
                        <p className="text-[11px] text-emerald-700 mt-1">
                          Tự động cố định theo tên Doanh nghiệp / Đoàn của hợp đồng {target.contractNumber}.
                        </p>
                      )}
                    </div>
                  </div>
                </div>
              )}
            </div>

            {/* Error Message */}
            {submitError && (
              <div className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-xl flex items-center gap-2">
                <AlertTriangle className="w-4 h-4 shrink-0 text-red-600" />
                <span>{submitError}</span>
              </div>
            )}

            {/* Action Buttons */}
            <div className="flex justify-end gap-2.5 pt-3 border-t border-neutral-200">
              <Button variant="secondary" onClick={onClose} disabled={isSubmitting} size="sm">
                Đóng / Giữ lại hợp đồng
              </Button>
              <Button
                variant="primary"
                onClick={handleConfirmCancel}
                isLoading={isSubmitting}
                disabled={!preview.isEligibleForCancellation}
                size="sm"
                className="bg-red-600 hover:bg-red-700 text-white font-bold"
              >
                Xác nhận Hủy Hợp Đồng Đoàn
              </Button>
            </div>
          </>
        )}
      </div>
    </Modal>
  );
};

export default CancelGroupContractModal;
