import { useRef, useState, type FormEvent } from 'react'
import { AlertCircle, Clock, ShieldCheck } from 'lucide-react'
import { getErrorStatus } from '../../../core/api/client'
import Button from '../../../core/components/ui/Button'
import Input from '../../../core/components/ui/Input'
import stayGuestService from '../../operation/services/stayGuest.service'
import type { DocumentType, Gender, StayGuestResponse, StayGuestUpdateRequest } from '../../operation/types/stayGuest.types'

const QUICK_NATIONALITIES = ['Việt Nam', 'Singapore', 'Hàn Quốc', 'Nhật Bản', 'Trung Quốc', 'Mỹ']
const QUICK_REASONS = ['Du lịch / Nghỉ dưỡng', 'Công tác / Hội nghị', 'Thăm thân']
const QUICK_CHECKOUT_HOURS = ['12:00', '14:00', '15:00', '18:00']

const vietnamDateTime = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short', timeStyle: 'short',
})
const toLocalInput = (value?: string) => value && Number.isFinite(Date.parse(value))
  ? vietnamDateTime.format(new Date(value)).replace(' ', 'T') : ''

function splitLocalDateTime(localDt: string): { date: string; time: string } {
  if (!localDt || !localDt.includes('T')) return { date: localDt || '', time: '12:00' }
  const [d, t] = localDt.split('T')
  return { date: d || '', time: (t || '12:00').slice(0, 5) }
}

function valuesOf(guest: StayGuestResponse) {
  return {
    fullName: guest.fullName ?? '',
    dateOfBirth: guest.dateOfBirth ?? '',
    gender: guest.gender ?? ('' as const),
    nationality: guest.nationality ?? '',
    documentType: guest.documentType ?? ('' as const),
    documentNumber: guest.documentNumber ?? '',
    permanentAddress: guest.permanentAddress ?? '',
    reasonForStay: guest.reasonForStay ?? '',
    visaNumber: guest.visaNumber ?? '',
    visaExpiryDate: guest.visaExpiryDate ?? '',
    entryDate: guest.entryDate ?? '',
    entryPort: guest.entryPort ?? '',
    expectedCheckOutTime: toLocalInput(guest.expectedCheckOutTime),
  }
}

export default function StayGuestEditForm({ guest, onSaved, onCancel, onBusyChange }: {
  guest: StayGuestResponse
  onSaved: () => void
  onCancel: () => void
  onBusyChange: (busy: boolean) => void
}) {
  const [base, setBase] = useState(guest)
  const [draft, setDraft] = useState(() => valuesOf(guest))
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const [needsReload, setNeedsReload] = useState(false)
  const lock = useRef(false)

  const isForeign = !['việt nam', 'viet nam', 'vietnam', 'vn', ''].includes(
    draft.nationality.trim().toLowerCase()
  )
  const isVnMinor = (() => {
    if (isForeign) return false
    if (base.guestType === 'CHILD' || base.guestType === 'INFANT') return true
    if (!draft.dateOfBirth) return false
    const dob = new Date(`${draft.dateOfBirth}T00:00:00`)
    if (Number.isNaN(dob.getTime())) return false
    const now = new Date()
    let age = now.getFullYear() - dob.getFullYear()
    const m = now.getMonth() - dob.getMonth()
    if (m < 0 || (m === 0 && now.getDate() < dob.getDate())) age--
    return age < 14
  })()

  function change<K extends keyof typeof draft>(field: K, value: typeof draft[K]) {
    setDraft(previous => ({ ...previous, [field]: value }))
  }

  async function reload() {
    if (lock.current) return
    lock.current = true
    setBusy(true)
    onBusyChange(true)
    try {
      const { result } = await stayGuestService.getById(guest.id)
      if (result.bookingRoomId !== guest.bookingRoomId || result.hotelId !== guest.hotelId) {
        setError('Khách không còn thuộc phòng này. Hãy đóng và mở lại hồ sơ từ danh sách.')
        return
      }
      const before = valuesOf(base)
      const latest = valuesOf(result)
      setDraft(previous => ({
        fullName: previous.fullName === before.fullName ? latest.fullName : previous.fullName,
        dateOfBirth: previous.dateOfBirth === before.dateOfBirth ? latest.dateOfBirth : previous.dateOfBirth,
        gender: previous.gender === before.gender ? latest.gender : previous.gender,
        nationality: previous.nationality === before.nationality ? latest.nationality : previous.nationality,
        documentType: previous.documentType === before.documentType ? latest.documentType : previous.documentType,
        documentNumber: previous.documentNumber === before.documentNumber ? latest.documentNumber : previous.documentNumber,
        permanentAddress: previous.permanentAddress === before.permanentAddress ? latest.permanentAddress : previous.permanentAddress,
        reasonForStay: previous.reasonForStay === before.reasonForStay ? latest.reasonForStay : previous.reasonForStay,
        visaNumber: previous.visaNumber === before.visaNumber ? latest.visaNumber : previous.visaNumber,
        visaExpiryDate: previous.visaExpiryDate === before.visaExpiryDate ? latest.visaExpiryDate : previous.visaExpiryDate,
        entryDate: previous.entryDate === before.entryDate ? latest.entryDate : previous.entryDate,
        entryPort: previous.entryPort === before.entryPort ? latest.entryPort : previous.entryPort,
        expectedCheckOutTime: previous.expectedCheckOutTime === before.expectedCheckOutTime
          ? latest.expectedCheckOutTime : previous.expectedCheckOutTime,
      }))
      setBase(result)
      setError('')
      setNeedsReload(false)
      setNotice('Đã tải lại hồ sơ và giữ các trường bạn đã sửa. Kiểm tra trước khi lưu.')
    } catch {
      setError('Chưa tải lại được hồ sơ. Các trường bạn nhập vẫn được giữ.')
    } finally {
      lock.current = false
      setBusy(false)
      onBusyChange(false)
    }
  }

  async function save(event: FormEvent) {
    event.preventDefault()
    if (lock.current || needsReload) return
    const original = valuesOf(base)
    const updates: StayGuestUpdateRequest = {}
    const textFields = ['fullName', 'nationality', 'documentNumber', 'permanentAddress', 'reasonForStay', 'visaNumber', 'entryPort'] as const
    for (const field of textFields) {
      if (draft[field].trim() !== original[field].trim()) updates[field] = draft[field].trim()
    }
    if (!draft.fullName.trim() || !draft.nationality.trim() || (!isVnMinor && original.documentNumber && !draft.documentNumber.trim())) {
      setError('Kiểm tra họ tên, quốc tịch và số giấy tờ trước khi lưu.')
      return
    }
    if ((original.dateOfBirth && !draft.dateOfBirth) || (original.gender && !draft.gender) ||
        (original.documentType && !draft.documentType) || (original.expectedCheckOutTime && !draft.expectedCheckOutTime)) {
      setError('Các trường ngày sinh, giới tính, loại giấy tờ và giờ trả phòng đã có giá trị cần được thay bằng giá trị hợp lệ.')
      return
    }
    if (draft.dateOfBirth && draft.dateOfBirth !== original.dateOfBirth) updates.dateOfBirth = draft.dateOfBirth
    if (draft.visaExpiryDate && draft.visaExpiryDate !== original.visaExpiryDate) updates.visaExpiryDate = draft.visaExpiryDate
    if (draft.entryDate && draft.entryDate !== original.entryDate) updates.entryDate = draft.entryDate
    if (draft.gender && draft.gender !== original.gender) updates.gender = draft.gender
    if (draft.documentType && draft.documentType !== original.documentType) updates.documentType = draft.documentType
    if (draft.expectedCheckOutTime && draft.expectedCheckOutTime !== original.expectedCheckOutTime) {
      const checkout = draft.expectedCheckOutTime + ':00+07:00'
      if (!Number.isFinite(Date.parse(checkout)) || (base.checkInTime && Date.parse(checkout) <= Date.parse(base.checkInTime))) {
        setError('Giờ trả phòng dự kiến phải sau giờ đến.')
        return
      }
      updates.expectedCheckOutTime = checkout
    }
    if (!Object.keys(updates).length) {
      setError('Hồ sơ chưa có thay đổi để lưu.')
      return
    }
    lock.current = true
    setBusy(true)
    onBusyChange(true)
    setError('')
    setNotice('')
    try {
      await stayGuestService.update(guest.id, updates)
      onSaved()
    } catch (reason) {
      const status = getErrorStatus(reason)
      if (status === 409 || status == null || status >= 500) {
        setNeedsReload(true)
        setError(status === 409
          ? 'Hồ sơ đang xung đột hoặc đã được xuất. Tải lại hồ sơ để kiểm tra trước khi tiếp tục.'
          : 'Chưa xác định được kết quả lưu. Tải lại hồ sơ để đối chiếu.')
      } else {
        setError(status === 403 ? 'Bạn không có quyền sửa hồ sơ này.' : 'Không thể lưu hồ sơ. Kiểm tra thông tin vừa nhập.')
      }
    } finally {
      lock.current = false
      setBusy(false)
      onBusyChange(false)
    }
  }

  const selectClass =
    'w-full h-10 md:h-12 rounded-xl border border-neutral-300 bg-white px-3 text-sm text-neutral-900 focus:outline-none focus:ring-2 focus:ring-red-600 focus:border-red-600'
  const fieldLabel = 'flex items-center justify-between text-xs font-semibold text-neutral-700 mb-1.5'
  const missingBadge = (
    <span className="inline-flex items-center gap-1 rounded bg-red-100 px-1.5 py-0.5 text-[10px] font-bold text-red-700">
      <AlertCircle className="w-2.5 h-2.5" /> Thiếu BCA
    </span>
  )
  const missingInputCls = (isMissing: boolean) =>
    isMissing ? 'border-red-400 bg-red-50/40' : ''

  const missingName = !draft.fullName.trim()
  const missingDob = !draft.dateOfBirth
  const missingGender = !draft.gender
  const missingNat = !draft.nationality.trim()
  const missingDocType = !isVnMinor && !draft.documentType
  const missingDocNum = !isVnMinor && !draft.documentNumber.trim()
  const missingAddress = !isForeign && !draft.permanentAddress.trim()

  const showVisaSection =
    isForeign ||
    Boolean(draft.visaNumber || draft.visaExpiryDate || draft.entryDate || draft.entryPort)

  const checkoutParts = splitLocalDateTime(draft.expectedCheckOutTime)
  const updateCheckoutPart = (nextDate: string, nextTime: string) => {
    const d = nextDate || checkoutParts.date || new Date().toISOString().slice(0, 10)
    const t = nextTime || checkoutParts.time || '12:00'
    change('expectedCheckOutTime', `${d}T${t}`)
  }

  return (
    <form onSubmit={save} className="space-y-4 rounded-xl border border-neutral-200 bg-neutral-50 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-neutral-200 pb-2.5">
        <div>
          <h4 className="text-sm font-bold text-neutral-900">Sửa hồ sơ khách lưu trú</h4>
          <p className="text-xs text-neutral-500">
            Phòng <strong className="text-neutral-800">{base.roomNumber || '—'}</strong> · Giờ đến (UTC+7):{' '}
            {toLocalInput(base.checkInTime).replace('T', ' ') || 'Chưa ghi nhận'}
          </p>
        </div>
        {missingName || missingDob || missingGender || missingNat || missingDocType || missingDocNum || missingAddress ? (
          <span className="inline-flex items-center gap-1 rounded-lg bg-red-50 border border-red-200 px-2.5 py-1 text-[11px] font-bold text-red-700">
            <AlertCircle className="w-3.5 h-3.5" /> Cần bổ sung các ô đánh dấu đỏ
          </span>
        ) : (
          <span className="inline-flex items-center gap-1 rounded-lg bg-emerald-50 border border-emerald-200 px-2.5 py-1 text-[11px] font-bold text-emerald-700">
            <ShieldCheck className="w-3.5 h-3.5" /> Đủ chuẩn BCA
          </span>
        )}
      </div>

      <fieldset disabled={busy} className="grid gap-3.5 sm:grid-cols-2">
        <div>
          <label htmlFor="edit-stay-name" className={fieldLabel}>
            <span>Họ và tên <span className="text-red-500">*</span></span>
            {missingName && missingBadge}
          </label>
          <Input
            id="edit-stay-name"
            value={draft.fullName}
            maxLength={250}
            required
            className={missingInputCls(missingName)}
            onChange={e => change('fullName', e.target.value)}
          />
        </div>

        <div>
          <label htmlFor="edit-stay-dob" className={fieldLabel}>
            <span>Ngày sinh</span>
            {missingDob && missingBadge}
          </label>
          <Input
            id="edit-stay-dob"
            type="date"
            value={draft.dateOfBirth}
            className={missingInputCls(missingDob)}
            onChange={e => change('dateOfBirth', e.target.value)}
          />
        </div>

        <div>
          <label htmlFor="edit-stay-gender" className={fieldLabel}>
            <span>Giới tính</span>
            {missingGender && missingBadge}
          </label>
          <select
            id="edit-stay-gender"
            className={`${selectClass} ${missingInputCls(missingGender)}`}
            value={draft.gender}
            onChange={e => change('gender', e.target.value as Gender | '')}
          >
            <option value="">Chưa cung cấp</option>
            <option value="MALE">Nam</option>
            <option value="FEMALE">Nữ</option>
            <option value="OTHER">Khác</option>
          </select>
        </div>

        <div>
          <label htmlFor="edit-stay-nationality" className={fieldLabel}>
            <span>Quốc tịch <span className="text-red-500">*</span></span>
            {missingNat && missingBadge}
          </label>
          <Input
            id="edit-stay-nationality"
            list="stay-nationalities-edit"
            value={draft.nationality}
            maxLength={100}
            required
            className={missingInputCls(missingNat)}
            onChange={e => change('nationality', e.target.value)}
          />
          <datalist id="stay-nationalities-edit">
            {QUICK_NATIONALITIES.map(nat => <option key={nat} value={nat} />)}
          </datalist>
          <div className="mt-1.5 flex flex-wrap gap-1">
            {QUICK_NATIONALITIES.map(nat => (
              <button
                key={nat}
                type="button"
                onClick={() => change('nationality', nat)}
                className={`px-2 py-0.5 rounded-md text-[10px] font-semibold cursor-pointer border transition-colors ${
                  draft.nationality.trim().toLowerCase() === nat.toLowerCase()
                    ? 'bg-neutral-900 text-white border-neutral-900'
                    : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-100'
                }`}
              >
                {nat}
              </button>
            ))}
          </div>
        </div>

        <div>
          <label htmlFor="edit-stay-doc-type" className={fieldLabel}>
            <span>Loại giấy tờ</span>
            {missingDocType && missingBadge}
          </label>
          <select
            id="edit-stay-doc-type"
            className={`${selectClass} ${missingInputCls(missingDocType)}`}
            value={draft.documentType}
            onChange={e => change('documentType', e.target.value as DocumentType | '')}
          >
            <option value="">Chưa cung cấp</option>
            <option value="CCCD">CCCD</option>
            <option value="PASSPORT">Hộ chiếu</option>
            <option value="VNEID">VNeID (Mức 2)</option>
            <option value="CMND">CMND</option>
            <option value="DRIVER_LICENSE">Giấy phép lái xe</option>
            <option value="OTHER">Khác (Trẻ em / Giấy khai sinh)</option>
          </select>
        </div>

        <div>
          <label htmlFor="edit-stay-document" className={fieldLabel}>
            <span>Số giấy tờ (CCCD / Passport / ĐDCN)</span>
            {missingDocNum && missingBadge}
          </label>
          <Input
            id="edit-stay-document"
            value={draft.documentNumber}
            maxLength={50}
            autoComplete="off"
            placeholder={isVnMinor ? 'Số ĐDCN (nếu có) hoặc để trống đi kèm người lớn' : '001200001234'}
            className={missingInputCls(missingDocNum)}
            onChange={e => change('documentNumber', e.target.value)}
          />
          {isVnMinor && (
            <p className="mt-1 text-[11px] text-neutral-500">
              Trẻ em VN dưới 14 tuổi đi cùng người lớn: có thể nhập Số ĐDCN (Giấy khai sinh/VNeID cha mẹ) hoặc để trống.
            </p>
          )}
          {isForeign && (
            <p className="mt-1 text-[11px] text-amber-700">
              Khách nước ngoài (kể cả trẻ em) bắt buộc nhập Số hộ chiếu riêng hoặc chung cha/mẹ.
            </p>
          )}
        </div>

        <div className="sm:col-span-2">
          <label htmlFor="edit-stay-address" className={fieldLabel}>
            <span>Địa chỉ thường trú / nơi cấp</span>
            {missingAddress && missingBadge}
          </label>
          <Input
            id="edit-stay-address"
            value={draft.permanentAddress}
            placeholder="VD: Phường Hải Châu 1, Quận Hải Châu, TP. Đà Nẵng"
            className={missingInputCls(missingAddress)}
            onChange={e => change('permanentAddress', e.target.value)}
          />
        </div>

        <div className="sm:col-span-2">
          <label htmlFor="edit-stay-checkout-date" className={fieldLabel}>
            <span className="inline-flex items-center gap-1">
              <Clock className="w-3.5 h-3.5 text-neutral-500" /> Giờ trả phòng dự kiến (UTC+7 · 24h)
            </span>
          </label>
          <div className="grid grid-cols-2 gap-2">
            <Input
              id="edit-stay-checkout-date"
              aria-label="Ngày trả phòng dự kiến"
              type="date"
              value={checkoutParts.date}
              onChange={e => updateCheckoutPart(e.target.value, checkoutParts.time)}
            />
            <Input
              id="edit-stay-checkout"
              aria-label="Giờ trả phòng dự kiến"
              type="time"
              value={checkoutParts.time}
              onChange={e => updateCheckoutPart(checkoutParts.date, e.target.value)}
            />
          </div>
          <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
            <span className="text-[11px] text-neutral-500">Chọn nhanh giờ:</span>
            {QUICK_CHECKOUT_HOURS.map(hr => (
              <button
                key={hr}
                type="button"
                onClick={() => updateCheckoutPart(checkoutParts.date, hr)}
                className={`px-2.5 py-0.5 rounded-md text-[11px] font-bold cursor-pointer border transition-colors ${
                  checkoutParts.time === hr
                    ? 'bg-red-600 text-white border-red-600'
                    : 'bg-white text-neutral-700 border-neutral-200 hover:bg-neutral-100'
                }`}
              >
                {hr}{hr === '12:00' ? ' (Chuẩn)' : ''}
              </button>
            ))}
          </div>
        </div>

        <div className="sm:col-span-2">
          <label htmlFor="edit-stay-reason" className={fieldLabel}>
            <span>Lý do lưu trú</span>
          </label>
          <Input
            id="edit-stay-reason"
            value={draft.reasonForStay}
            maxLength={150}
            onChange={e => change('reasonForStay', e.target.value)}
          />
          <div className="mt-1.5 flex flex-wrap gap-1.5">
            {QUICK_REASONS.map(rs => (
              <button
                key={rs}
                type="button"
                onClick={() => change('reasonForStay', rs)}
                className={`px-2.5 py-0.5 rounded-md text-[11px] font-semibold cursor-pointer border transition-colors ${
                  draft.reasonForStay.trim() === rs
                    ? 'bg-neutral-900 text-white border-neutral-900'
                    : 'bg-white text-neutral-600 border-neutral-200 hover:bg-neutral-100'
                }`}
              >
                {rs}
              </button>
            ))}
          </div>
        </div>

        {showVisaSection && (
          <div className="sm:col-span-2 grid gap-3 sm:grid-cols-2 rounded-xl border border-blue-200 bg-blue-50/60 p-3">
            <div className="sm:col-span-2 text-xs font-bold text-blue-900">
              Thông tin thị thực & nhập cảnh (Khách nước ngoài · Điều 33 Luật 47/2014 & 23/2023)
            </div>
            <div>
              <label htmlFor="edit-stay-visa" className={fieldLabel}>Số Visa / Thẻ tạm trú</label>
              <Input id="edit-stay-visa" value={draft.visaNumber} maxLength={50} placeholder="VD: VR-123456" onChange={e => change('visaNumber', e.target.value)} />
            </div>
            <div>
              <label htmlFor="edit-stay-visa-exp" className={fieldLabel}>Hạn Visa</label>
              <Input id="edit-stay-visa-exp" type="date" value={draft.visaExpiryDate} onChange={e => change('visaExpiryDate', e.target.value)} />
            </div>
            <div>
              <label htmlFor="edit-stay-entry-date" className={fieldLabel}>Ngày nhập cảnh</label>
              <Input id="edit-stay-entry-date" type="date" value={draft.entryDate} onChange={e => change('entryDate', e.target.value)} />
            </div>
            <div>
              <label htmlFor="edit-stay-entry-port" className={fieldLabel}>Cửa khẩu nhập cảnh</label>
              <Input id="edit-stay-entry-port" value={draft.entryPort} maxLength={100} placeholder="VD: Nội Bài / Tân Sơn Nhất" onChange={e => change('entryPort', e.target.value)} />
            </div>
          </div>
        )}
      </fieldset>
      {error && <p className="text-sm font-medium text-red-700" role="alert">{error}</p>}
      {notice && <p className="text-sm text-neutral-700" role="status">{notice}</p>}
      <div className="flex flex-wrap justify-end gap-2 pt-2 border-t border-neutral-200">
        <Button type="button" variant="outline" disabled={busy} onClick={onCancel}>Hủy sửa</Button>
        {needsReload ? <Button type="button" isLoading={busy} onClick={() => void reload()}>Tải lại hồ sơ</Button>
          : <Button type="submit" isLoading={busy}>Lưu thay đổi</Button>}
      </div>
    </form>
  )
}
