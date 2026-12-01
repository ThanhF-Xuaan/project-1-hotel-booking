import { useEffect, useRef, useState, type FormEvent } from 'react'
import {
  AlertTriangle,
  BedDouble,
  Building2,
  Calendar,
  CheckCircle2,
  Clock,
  Download,
  FileSpreadsheet,
  Filter,
  Pencil,
  RefreshCw,
  RotateCw,
  ShieldCheck,
  Trash2,
} from 'lucide-react'
import { getErrorStatus } from '../../../core/api/client'
import type { PageResponse } from '../../../core/api/types'
import Button from '../../../core/components/ui/Button'
import Input from '../../../core/components/ui/Input'
import Modal, { ConfirmModal } from '../../../core/components/ui/Modal'
import Pagination from '../../../core/components/ui/Pagination'
import { downloadFile } from '../../../core/utils/downloadFile'
import { hasAnyRole } from '../../auth/utils/token.utils'
import LodgingGuestEditDialog from '../components/LodgingGuestEditDialog'
import { isEmptyLodgingExport, loadLodgingHotels, lodgingExportCause, lodgingService } from '../services/lodging.service'
import stayGuestService from '../services/stayGuest.service'
import { LODGING_STATUS_LABELS, type LodgingCategory, type LodgingExportRequest, type LodgingQueueItem, type LodgingStatus } from '../types/lodging.types'

const panel = 'space-y-4 rounded-2xl border border-neutral-200 bg-white p-5 shadow-2xs'
const selectStyle =
  'w-full h-10 md:h-12 rounded-xl border border-neutral-300 bg-white px-3 text-sm text-neutral-900 focus:outline-none focus:ring-2 focus:ring-red-600 focus:border-red-600'
const cell = 'px-3.5 py-3 text-left align-middle'
const emptyFilters = { status: '', from: '', to: '', category: '' } as const
const reconcileFilters = { ...emptyFilters, status: 'EXPORTED' as const }
const reconciliationNotice = 'Chưa xác định được kết quả xuất. Đối chiếu thời gian và mã đợt trong danh sách Đã xuất file trước khi xuất lại.'
type Filters = { status: LodgingStatus | ''; from: string; to: string; category: LodgingCategory | '' }
type Hotel = { id: number; name: string }
type LoadedPage = { key: string; data?: PageResponse<LodgingQueueItem>; error?: string }
type GuestAction = { type: 'edit' | 'delete'; row: LodgingQueueItem }

const QUICK_CUTOFF_HOURS = [12, 20, 23]

const STATUS_BADGE_MAP: Record<string, string> = {
  PENDING: 'bg-blue-50 text-blue-700 border-blue-200',
  PROCESSING: 'bg-indigo-50 text-indigo-700 border-indigo-200',
  EXPORTED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  ERROR: 'bg-red-50 text-red-700 border-red-200',
  FAILED: 'bg-red-50 text-red-700 border-red-200',
  CANCELLED: 'bg-neutral-100 text-neutral-500 border-neutral-200',
}

function isExportLocked(row: LodgingQueueItem) {
  return row.status === 'EXPORTED' || row.status === 'PROCESSING' || Boolean(row.exportedAt)
}

function canDeleteGuest(row: LodgingQueueItem) {
  return !isExportLocked(row) && ['PENDING', 'ERROR', 'FAILED'].includes(row.status)
}

const vietnamDate = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short' })
const vietnamTime = new Intl.DateTimeFormat('vi-VN', {
  timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short', timeStyle: 'short',
})

function displayTime(value?: string) {
  return value && Number.isFinite(Date.parse(value)) ? vietnamTime.format(new Date(value)) : '—'
}

function computeDeclarationDeadlineStatus(row: LodgingQueueItem, nowMs: number): { text: string; overdue: boolean } | null {
  const arrivalRaw = row.stayGuest?.checkInTime
  if (!arrivalRaw || !Number.isFinite(Date.parse(arrivalRaw))) return null
  const arrivalMs = Date.parse(arrivalRaw)
  const vnDateStr = vietnamDate.format(new Date(arrivalMs))
  const vnParts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Ho_Chi_Minh',
    hour: '2-digit',
    hour12: false,
  }).format(new Date(arrivalMs))
  const hour = Number(vnParts)
  if (Number.isFinite(hour) && hour >= 23) {
    const nextDayBase = Date.parse(`${vnDateStr}T00:00:00+07:00`) + 24 * 60 * 60 * 1000
    const deadlineMs = nextDayBase + 8 * 60 * 60 * 1000
    return {
      text: 'VN: Trước 08:00 hôm sau · NN: 12h',
      overdue: Number.isFinite(deadlineMs) && nowMs > deadlineMs,
    }
  }
  const deadlineMs = Date.parse(`${vnDateStr}T23:00:00+07:00`)
  return {
    text: 'VN: Trước 23:00 cùng ngày · NN: 12h',
    overdue: Number.isFinite(deadlineMs) && nowMs > deadlineMs,
  }
}

function ExportDialog({ hotel, hotels, activeFilters, selectHotel, busy, close, confirm }: {
  hotel: Hotel
  hotels?: Hotel[]
  activeFilters: Filters
  selectHotel: (id: number) => void
  busy: boolean
  close: () => void
  confirm: (request: LodgingExportRequest) => void
}) {
  const today = vietnamDate.format(new Date())
  const [date, setDate] = useState(() => activeFilters.to || activeFilters.from || today)
  const [useRange, setUseRange] = useState(() => Boolean(activeFilters.from))
  const [fromDate, setFromDate] = useState(() => activeFilters.from || activeFilters.to || today)
  const [hour, setHour] = useState('23')
  const [category, setCategory] = useState<LodgingCategory>(() => activeFilters.category || 'VIETNAMESE')
  const invalidRange = Boolean(useRange && fromDate && date && fromDate > date)
  const nonPendingFilter = Boolean(activeFilters.status && activeFilters.status !== 'PENDING')
  return <Modal isOpen title="Xuất Excel khai báo lưu trú BCA" onClose={close} maxWidth="lg">
    <form className="space-y-4" onSubmit={event => {
      event.preventDefault()
      if (!busy && !invalidRange && date && (!useRange || fromDate) && hour !== '' && Number.isInteger(Number(hour)) && +hour >= 0 && +hour <= 23) {
        confirm({
          hotelId: hotel.id,
          date,
          fromDate: useRange ? fromDate : undefined,
          cutOffHour: Number(hour),
          category,
        })
      }
    }}>
      <fieldset disabled={busy} className="grid gap-3.5 sm:grid-cols-2">
        {hotels ? (
          <div className="sm:col-span-2">
            <label htmlFor="export-hotel-select" className="block text-xs font-semibold text-neutral-700 mb-1.5">
              Khách sạn xuất báo cáo
            </label>
            <select id="export-hotel-select" className={selectStyle} value={hotel.id} onChange={e => selectHotel(Number(e.target.value))}>
              {hotels.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select>
          </div>
        ) : (
          <div className="sm:col-span-2 flex items-center gap-2 rounded-xl bg-neutral-50 border border-neutral-200 px-3 py-2.5 text-sm">
            <Building2 className="w-4 h-4 text-red-600 shrink-0" />
            <span>Khách sạn: <strong className="text-neutral-900">{hotel.name}</strong></span>
          </div>
        )}

        <div className="sm:col-span-2 rounded-xl border border-neutral-200 bg-neutral-50/70 p-3 space-y-2.5">
          <label className="inline-flex items-center gap-2 text-xs font-semibold text-neutral-800 cursor-pointer">
            <input
              type="checkbox"
              className="h-4 w-4 rounded border-neutral-300 text-red-600 focus:ring-red-600"
              checked={useRange}
              onChange={e => setUseRange(e.target.checked)}
            />
            <span>Chỉ xuất theo khoảng ngày nhận phòng đang lọc (không gộp hồ sơ tồn cũ)</span>
          </label>
          {useRange ? (
            <div>
              <label htmlFor="export-from-date" className="block text-xs font-semibold text-neutral-700 mb-1">Từ ngày check-in (UTC+7)</label>
              <Input id="export-from-date" type="date" value={fromDate} onChange={e => setFromDate(e.target.value)} required />
            </div>
          ) : (
            <p className="text-[11px] text-neutral-500">
              Đang bật chế độ chuẩn BCA: gom toàn bộ hồ sơ <strong>Chờ xuất</strong> từ các ngày trước đến hết giờ chốt.
            </p>
          )}
          {invalidRange && (
            <p role="alert" className="text-xs font-semibold text-red-600">
              Từ ngày không được sau ngày báo cáo.
            </p>
          )}
        </div>

        <div>
          <label htmlFor="export-date" className="block text-xs font-semibold text-neutral-700 mb-1.5">Đến ngày báo cáo</label>
          <Input id="export-date" type="date" value={date} onChange={e => setDate(e.target.value)} required />
        </div>

        <div>
          <label htmlFor="export-hour" className="block text-xs font-semibold text-neutral-700 mb-1.5">Giờ chốt (UTC+7)</label>
          <Input id="export-hour" type="number" min={0} max={23} step={1} value={hour}
            onChange={e => setHour(e.target.value)} required />
          <div className="mt-1.5 flex flex-wrap gap-1.5">
            {QUICK_CUTOFF_HOURS.map(h => (
              <button
                key={h}
                type="button"
                onClick={() => setHour(String(h))}
                className={`px-2 py-0.5 rounded-md text-[11px] font-bold cursor-pointer border transition-colors ${
                  Number(hour) === h
                    ? 'bg-red-600 text-white border-red-600'
                    : 'bg-white text-neutral-700 border-neutral-200 hover:bg-neutral-100'
                }`}
              >
                {h}:00{h === 23 ? ' (Chuẩn BCA)' : ''}
              </button>
            ))}
          </div>
        </div>

        <div className="sm:col-span-2 space-y-1.5">
          <span className="block text-xs font-semibold text-neutral-700">Nhóm khách & Mẫu file Excel</span>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
            <button
              type="button"
              onClick={() => setCategory('VIETNAMESE')}
              className={`p-3 rounded-xl border text-left transition-all cursor-pointer ${
                category === 'VIETNAMESE'
                  ? 'border-red-600 bg-red-50/60 ring-1 ring-red-600'
                  : 'border-neutral-200 bg-white hover:bg-neutral-50'
              }`}
            >
              <div className="text-xs font-bold text-neutral-900">Khách Việt Nam</div>
              <div className="text-[11px] text-neutral-500 mt-0.5">13 cột chuẩn Thong_Bao_Luu_Tru_VN (CCCD / VNeID / Trẻ em)</div>
            </button>
            <button
              type="button"
              onClick={() => setCategory('FOREIGNER')}
              className={`p-3 rounded-xl border text-left transition-all cursor-pointer ${
                category === 'FOREIGNER'
                  ? 'border-red-600 bg-red-50/60 ring-1 ring-red-600'
                  : 'border-neutral-200 bg-white hover:bg-neutral-50'
              }`}
            >
              <div className="text-xs font-bold text-neutral-900">Khách nước ngoài</div>
              <div className="text-[11px] text-neutral-500 mt-0.5">Kèm 4 cột Visa / Hạn Visa / Ngày & Cửa khẩu nhập cảnh</div>
            </button>
          </div>
        </div>
      </fieldset>
      {nonPendingFilter && (
        <p className="text-xs text-amber-800 bg-amber-50 border border-amber-200 rounded-xl p-3">
          Bộ lọc bảng đang xem trạng thái <strong>{LODGING_STATUS_LABELS[activeFilters.status as LodgingStatus]}</strong>. File khai báo BCA chỉ tổng hợp các hồ sơ ở trạng thái <strong>Chờ xuất</strong> để tránh khai báo trùng.
        </p>
      )}
      <p className="text-xs text-neutral-600 bg-neutral-50 border border-neutral-200 rounded-xl p-3">
        {useRange
          ? <>File chỉ gồm các hồ sơ <strong>Chờ xuất</strong> có giờ nhận phòng từ <strong>{fromDate} 00:00</strong> đến hết giờ chốt <strong>{date} {hour}:59</strong>.</>
          : <>File gồm các hồ sơ ở trạng thái <strong>Chờ xuất</strong> đến hết giờ chốt (bao gồm hồ sơ tồn từ ngày trước).</>} Sau khi tạo file, hệ thống đánh dấu các hồ sơ trong đợt là <strong>Đã xuất file</strong>.
      </p>
      <div className="flex justify-end gap-2 pt-1">
        <Button type="button" variant="outline" disabled={busy} onClick={close}>Hủy</Button>
        <Button type="submit" isLoading={busy} disabled={invalidRange}>
          <FileSpreadsheet className="w-4 h-4 mr-1.5" /> Xác nhận xuất Excel
        </Button>
      </div>
    </form>
  </Modal>
}

function Queue({ hotel, hotels, exportOpen, setExportOpen, selectHotel }: {
  hotel: Hotel
  hotels?: Hotel[]
  exportOpen: boolean
  setExportOpen: (open: boolean) => void
  selectHotel: (id: number) => void
}) {
  const pendingKey = 'lodging-export-pending:' + hotel.id
  const [uncertainExport, setUncertainExport] = useState(() => sessionStorage.getItem(pendingKey) === '1')
  const [draft, setDraft] = useState<Filters>(() => uncertainExport ? reconcileFilters : emptyFilters)
  const [filters, setFilters] = useState<Filters>(() => uncertainExport ? reconcileFilters : emptyFilters)
  const [page, setPage] = useState(0)
  const [version, setVersion] = useState(0)
  const [clockTickMs] = useState(() => Date.now())
  const [loaded, setLoaded] = useState<LoadedPage>()
  const [dateError, setDateError] = useState('')
  const [message, setMessage] = useState<{ text: string; error?: boolean }>()
  const [action, setAction] = useState<'export' | 'delete' | number>()
  const [guestAction, setGuestAction] = useState<GuestAction>()
  const lock = useRef(false)
  const canManageDeletion = hasAnyRole(['CHAIN_ADMIN', 'PROPERTY_MANAGER'])
  const actionsDisabled = action !== undefined || guestAction !== undefined || exportOpen

  const { status, from, to, category } = filters
  const key = JSON.stringify([status, from, to, category, page, version])
  const result = loaded?.key === key ? loaded : undefined
  const data = result?.data
  const canClearFilters = Boolean(draft.status || draft.from || draft.to || draft.category || status || from || to || category)

  useEffect(() => {
    const request = new AbortController()
    void lodgingService.filter({
      hotelId: hotel.id, page, pageSize: 10, status: status || undefined,
      fromDate: from ? from + 'T00:00:00+07:00' : undefined,
      toDate: to ? to + 'T23:59:59.999999+07:00' : undefined,
      category: category || undefined,
    }, request.signal).then(
      response => { if (!request.signal.aborted) setLoaded({ key, data: response }) },
      error => {
        if (request.signal.aborted) return
        setLoaded({ key, error: getErrorStatus(error) === 403
          ? 'Bạn không có quyền xem hàng đợi của khách sạn này.' : 'Không thể tải hàng đợi lưu trú.' })
      },
    )
    return () => request.abort()
  }, [hotel.id, page, status, from, to, category, key])

  const refresh = () => setVersion(value => value + 1)

  function updateDraftAndFilter(next: Partial<Filters>) {
    const updated = { ...draft, ...next }
    setDraft(updated)
    if (updated.from && updated.to && updated.from > updated.to) {
      setDateError('Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.')
      return
    }
    setDateError('')
    setPage(0)
    setFilters(updated)
  }

  function applyFilters(event: FormEvent) {
    event.preventDefault()
    if (draft.from && draft.to && draft.from > draft.to) {
      setDateError('Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.')
      return
    }
    setDateError('')
    setPage(0)
    setFilters(draft)
    refresh()
  }

  function clearFilters() {
    setDraft(emptyFilters)
    setFilters(emptyFilters)
    setDateError('')
    setPage(0)
    refresh()
  }

  async function retry(id: number) {
    if (lock.current) return
    lock.current = true
    setAction(id)
    setMessage(undefined)
    try {
      const row = await lodgingService.retry(id)
      setMessage({ text: row.status === 'PENDING' ? 'Hồ sơ đã chuyển sang Chờ xuất.' : 'Hồ sơ vẫn cần bổ sung thông tin.' })
    } catch {
      setMessage({ text: 'Không thể kiểm tra lại hồ sơ. Hãy đối chiếu trạng thái vừa tải.', error: true })
    } finally {
      lock.current = false
      setAction(undefined)
      setPage(0)
      refresh()
    }
  }

  async function deleteGuest() {
    if (lock.current || guestAction?.type !== 'delete' || !canManageDeletion) return
    const { row } = guestAction
    if (row.hotelId !== hotel.id || !canDeleteGuest(row)) return
    lock.current = true
    setAction('delete')
    setMessage(undefined)
    try {
      await stayGuestService.delete([row.stayGuestId])
      setMessage({ text: 'Đã xóa mềm hồ sơ và hủy mục tương ứng trong hàng đợi.' })
    } catch (error) {
      const status = getErrorStatus(error)
      setMessage({ error: true, text: status === 403 ? 'Bạn không có quyền xóa hồ sơ này.'
        : status === 409 ? 'Hồ sơ đang xử lý, đã xuất hoặc vừa thay đổi. Hãy kiểm tra trạng thái mới.'
          : 'Chưa xác nhận được kết quả xóa. Hãy đối chiếu hàng đợi trước khi thử lại.' })
    } finally {
      lock.current = false
      setAction(undefined)
      setGuestAction(undefined)
      setPage(0)
      refresh()
    }
  }

  async function exportWorkbook(request: LodgingExportRequest) {
    if (lock.current || uncertainExport) return
    lock.current = true
    setAction('export')
    setMessage(undefined)
    sessionStorage.setItem(pendingKey, '1')
    try {
      const file = await lodgingService.exportWorkbook(request)
      const rangePart = request.fromDate ? request.fromDate + '-den-' + request.date : request.date
      downloadFile(file, 'luu-tru-doi-soat-' + request.hotelId + '-' + rangePart + '-' + request.category.toLowerCase() + '.xlsx')
      sessionStorage.removeItem(pendingKey)
      setMessage({ text: 'Đã tạo file Excel đối soát. Danh sách đã được yêu cầu làm mới.' })
    } catch (error) {
      const cause = lodgingExportCause(error)
      const http = getErrorStatus(cause)
      if (http == null || http >= 500) {
        setDraft(reconcileFilters)
        setFilters(reconcileFilters)
        setDateError('')
        setUncertainExport(true)
      } else {
        sessionStorage.removeItem(pendingKey)
        setMessage({ text: await isEmptyLodgingExport(cause)
          ? 'Không có hồ sơ phù hợp với ngày chốt và nhóm khách đã chọn.'
          : 'Không thể xuất file. Kiểm tra quyền và tham số xuất.', error: true })
      }
    } finally {
      lock.current = false
      setAction(undefined)
      setExportOpen(false)
      setPage(0)
      refresh()
    }
  }

  const todayStr = vietnamDate.format(new Date())
  const statusQuickTabs: Array<{ value: Filters['status']; label: string }> = [
    { value: '', label: 'Tất cả' },
    { value: 'PENDING', label: 'Chờ xuất file' },
    { value: 'ERROR', label: 'Cần bổ sung (Lỗi)' },
    { value: 'EXPORTED', label: 'Đã xuất file' },
    { value: 'CANCELLED', label: 'Đã hủy' },
  ]
  const categoryQuickTabs: Array<{ value: Filters['category']; label: string }> = [
    { value: '', label: 'Tất cả nhóm' },
    { value: 'VIETNAMESE', label: 'Việt Nam' },
    { value: 'FOREIGNER', label: 'Nước ngoài' },
  ]

  return <section className={panel} aria-label="Hàng đợi lưu trú">
    {/* HÀNG 1: SEARCH & FILTER BAR */}
    <div className="flex flex-wrap items-center justify-between gap-3 border-b border-neutral-200 pb-4">
      <div className="flex flex-col gap-2">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="inline-flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-neutral-500 mr-1">
            <Filter className="w-3.5 h-3.5 text-red-600" /> Trạng thái:
          </span>
          {statusQuickTabs.map(tab => (
            <button
              key={tab.value || 'ALL'}
              type="button"
              disabled={uncertainExport}
              onClick={() => updateDraftAndFilter({ status: tab.value })}
              className={`px-3 py-1.5 rounded-xl text-xs font-bold transition-colors cursor-pointer disabled:opacity-50 ${
                draft.status === tab.value
                  ? 'bg-neutral-900 text-white shadow-2xs'
                  : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="inline-flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-neutral-500 mr-1">
            Nhóm khách:
          </span>
          {categoryQuickTabs.map(tab => (
            <button
              key={tab.value || 'ALL_CAT'}
              type="button"
              disabled={uncertainExport}
              onClick={() => updateDraftAndFilter({ category: tab.value })}
              className={`px-2.5 py-1 rounded-lg text-xs font-bold transition-colors cursor-pointer disabled:opacity-50 border ${
                draft.category === tab.value
                  ? 'bg-red-600 text-white border-red-600 shadow-2xs'
                  : 'bg-white text-neutral-700 border-neutral-200 hover:bg-neutral-100'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={actionsDisabled || uncertainExport}
          onClick={() => updateDraftAndFilter({ from: todayStr, to: todayStr })}
        >
          <Calendar className="w-3.5 h-3.5 mr-1.5 text-red-600" /> Hôm nay
        </Button>
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={!result}
          onClick={refresh}
        >
          <RefreshCw className={`w-3.5 h-3.5 mr-1.5 ${!result ? 'animate-spin' : ''}`} /> Làm mới
        </Button>
        <Button disabled={actionsDisabled || uncertainExport} onClick={() => setExportOpen(true)}>
          <Download className="h-4 w-4 mr-1.5" aria-hidden="true" /> Xuất Excel đối soát
        </Button>
      </div>
    </div>

    {/* HÀNG 2: BỘ LỌC NGÀY & TRẠNG THÁI CHI TIẾT */}
    <form onSubmit={applyFilters} className="grid items-end gap-3 sm:grid-cols-2 lg:grid-cols-4 bg-neutral-50 border border-neutral-200 rounded-xl p-3.5">
      <div>
        <label htmlFor="lodging-status-select" className="block text-xs font-semibold text-neutral-700 mb-1.5">Trạng thái</label>
        <select id="lodging-status-select" className={selectStyle} value={draft.status} disabled={uncertainExport}
          onChange={e => updateDraftAndFilter({ status: e.target.value as Filters['status'] })}>
          <option value="">Tất cả</option>
          {Object.entries(LODGING_STATUS_LABELS).filter(([value]) => value !== 'FAILED')
            .map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>
      </div>
      <div>
        <label htmlFor="lodging-from-date" className="block text-xs font-semibold text-neutral-700 mb-1.5">Ngày vào hàng đợi từ</label>
        <Input id="lodging-from-date" type="date" value={draft.from} disabled={uncertainExport}
          aria-describedby="lodging-date-filter-help"
          onChange={e => updateDraftAndFilter({ from: e.target.value })} />
      </div>
      <div>
        <label htmlFor="lodging-to-date" className="block text-xs font-semibold text-neutral-700 mb-1.5">Ngày vào hàng đợi đến</label>
        <Input id="lodging-to-date" type="date" value={draft.to} disabled={uncertainExport}
          aria-describedby="lodging-date-filter-help"
          onChange={e => updateDraftAndFilter({ to: e.target.value })} />
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2 pb-1">
        {canClearFilters ? (
          <Button type="button" variant="outline" disabled={actionsDisabled || uncertainExport}
            onClick={clearFilters}>Xóa bộ lọc</Button>
        ) : <span />}
        {data && (
          <span className="text-xs font-semibold text-neutral-600">
            Tổng: <strong className="text-neutral-900">{data.totalElements}</strong> hồ sơ
          </span>
        )}
      </div>
      <p id="lodging-date-filter-help" className="text-xs text-neutral-500 sm:col-span-2 lg:col-span-4">
        Múi giờ Việt Nam (UTC+7) • Công dân VN cần khai báo trước <strong>23:00 cùng ngày</strong> (trước 08:00 nếu đến sau 23:00); Khách nước ngoài trong <strong>12 giờ</strong>.
      </p>
    </form>

    {dateError && <div role="alert" className="p-3 rounded-xl bg-red-50 border border-red-200 text-xs font-semibold text-red-700">{dateError}</div>}
    {message && (
      <div
        role={message.error ? 'alert' : 'status'}
        className={`p-3 rounded-xl border text-xs font-semibold flex items-center gap-2 ${
          message.error ? 'bg-red-50 border-red-200 text-red-700' : 'bg-emerald-50 border-emerald-200 text-emerald-800'
        }`}
      >
        {message.error ? <AlertTriangle className="w-4 h-4 shrink-0" /> : <CheckCircle2 className="w-4 h-4 shrink-0" />}
        <span>{message.text}</span>
      </div>
    )}
    {uncertainExport && <div role="alert" className="p-3 rounded-xl bg-red-50 border border-red-200 text-xs font-semibold text-red-700">{reconciliationNotice}</div>}
    {uncertainExport && data && <Button variant="outline" onClick={() => {
      sessionStorage.removeItem(pendingKey)
      setUncertainExport(false)
    }}>Đã đối chiếu trạng thái xuất</Button>}

    {!result && (
      <div role="status" className="py-12 text-center text-sm text-neutral-500 flex items-center justify-center gap-2">
        <RefreshCw className="w-4 h-4 animate-spin text-red-600" />
        Đang tải danh sách hàng đợi lưu trú...
      </div>
    )}
    {result?.error && <div className="p-4 rounded-xl bg-red-50 border border-red-200 space-y-2">
      <p role="alert" className="text-sm font-medium text-red-700">{result.error}</p>
      <Button variant="outline" size="sm" onClick={refresh}>Tải lại hàng đợi</Button>
    </div>}

    {data?.empty && (
      <div role="status" className="py-12 px-4 text-center border-2 border-dashed border-neutral-200 rounded-2xl bg-neutral-50/50 space-y-2">
        <ShieldCheck className="w-10 h-10 mx-auto text-neutral-300" />
        <p className="text-sm font-bold text-neutral-700">Chưa có hồ sơ lưu trú nào khớp bộ lọc</p>
        <p className="text-xs text-neutral-500 max-w-md mx-auto">
          Hồ sơ khách đoàn & khách lẻ tự động được đồng bộ vào đây sau khi Check-in nhận phòng tại quầy.
        </p>
      </div>
    )}

    {/* HÀNG 3: DATA TABLE & PAGINATION */}
    {data && !data.empty && <>
      <div className="overflow-x-auto rounded-xl border border-neutral-200">
        <table className="w-full min-w-[60rem] text-xs">
          <thead className="bg-neutral-900 text-white uppercase text-[11px]">
            <tr>
              {['Khách lưu trú', 'Phòng', 'Giờ đến & Hạn BCA',
                'Trạng thái', 'Thông tin cần bổ sung', 'Đợt xuất Excel', 'Thao tác'].map(label =>
                <th key={label} scope="col" className="px-3.5 py-3 text-left font-bold tracking-wider">{label}</th>)}
            </tr>
          </thead>
          <tbody className="divide-y divide-neutral-100 bg-white">
            {data.content.map(row => {
              const guest = row.stayGuest
              const needsCorrection = row.status === 'ERROR' || row.status === 'FAILED'
              const hasGuest = Boolean(guest && row.stayGuestId > 0 && row.hotelId === hotel.id)
              const locked = isExportLocked(row)
              const deadline = computeDeclarationDeadlineStatus(row, clockTickMs)
              const badgeCls = STATUS_BADGE_MAP[row.status] || 'bg-neutral-100 text-neutral-800 border-neutral-200'
              return <tr key={row.id} className="hover:bg-neutral-50/80 transition-colors">
                <th scope="row" className={cell}>
                  <div className="font-bold text-neutral-900 text-sm">{guest?.fullName || '—'}</div>
                  <div className="flex items-center gap-2 mt-0.5 text-[11px] text-neutral-500">
                    <span className="font-mono">Hồ sơ #{row.stayGuestId}</span>
                    {guest?.bookingId ? <span>· Booking #{guest.bookingId}</span> : null}
                  </div>
                </th>
                <td className={cell}>
                  <span className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-neutral-100 border border-neutral-200 font-mono font-bold text-neutral-800">
                    <BedDouble className="w-3.5 h-3.5 text-red-600" />
                    {guest?.roomNumber || '—'}
                  </span>
                </td>
                <td className={cell}>
                  <div className="font-medium text-neutral-800">{displayTime(guest?.checkInTime)}</div>
                  {deadline && row.status !== 'EXPORTED' && row.status !== 'CANCELLED' && (
                    <div className={`inline-flex items-center gap-1 text-[10px] font-semibold mt-0.5 ${needsCorrection || deadline.overdue ? 'text-red-600 font-bold' : 'text-amber-700'}`}>
                      <Clock className="w-3 h-3 shrink-0" /> {deadline.text}{deadline.overdue ? ' (Quá hạn BCA)' : ''}
                    </div>
                  )}
                </td>
                <td className={cell}>
                  <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[11px] font-bold ${badgeCls}`}>
                    {LODGING_STATUS_LABELS[row.status] || row.status}
                  </span>
                </td>
                <td className={cell}>
                  {row.errorMessage?.trim() ? (
                    <span className={row.status === 'PENDING' ? 'text-amber-700 font-medium' : 'text-red-700 font-medium'}>
                      {row.errorMessage.trim()}
                    </span>
                  ) : needsCorrection ? (
                    <span className="text-amber-800">Chưa ghi lý do lỗi.</span>
                  ) : (
                    <span className="text-neutral-400">—</span>
                  )}
                </td>
                <td className={cell}>
                  <div className="font-mono text-neutral-700">{row.batchReference || '—'}</div>
                  {row.exportedAt && <div className="text-[11px] text-neutral-500">{displayTime(row.exportedAt)}</div>}
                </td>
                <td className={cell}>
                  <div className="flex flex-wrap gap-1.5">
                    {needsCorrection && <Button type="button" size="sm" variant="outline"
                      disabled={actionsDisabled} isLoading={action === row.id}
                      className="!w-8 !h-8 !px-0" aria-label="Kiểm tra lại hồ sơ"
                      title="Kiểm tra lại hồ sơ lưu trú"
                      onClick={() => void retry(row.id)}>
                      <RotateCw className="size-3.5" aria-hidden="true" />
                    </Button>}
                    <Button type="button" size="sm" variant={needsCorrection ? 'primary' : 'outline'} disabled={actionsDisabled || !hasGuest || locked}
                      className="!w-8 !h-8 !px-0" aria-label="Sửa hồ sơ lưu trú"
                      title={!hasGuest ? 'Thiếu liên kết hồ sơ' : locked ? 'Hồ sơ đã xuất hoặc đang xử lý' : 'Sửa hồ sơ lưu trú'}
                      onClick={() => setGuestAction({ type: 'edit', row })}>
                      <Pencil className="size-3.5" aria-hidden="true" />
                    </Button>
                    {canManageDeletion && <Button type="button" size="sm" variant="outline"
                      disabled={actionsDisabled || !hasGuest || !canDeleteGuest(row)}
                      className="!w-8 !h-8 !px-0 text-red-700" aria-label="Xóa mềm hồ sơ lưu trú"
                      title={!hasGuest ? 'Thiếu liên kết hồ sơ' : !canDeleteGuest(row)
                        ? 'Chỉ xóa hồ sơ chưa xuất và không đang xử lý' : 'Xóa mềm hồ sơ lưu trú'}
                      onClick={() => setGuestAction({ type: 'delete', row })}>
                      <Trash2 className="size-3.5" aria-hidden="true" />
                    </Button>}
                  </div>
                </td>
              </tr>
            })}
          </tbody>
        </table>
      </div>
      <Pagination {...data} onPageChange={setPage} />
    </>}
    {guestAction?.type === 'edit' && <LodgingGuestEditDialog key={guestAction.row.stayGuestId} row={guestAction.row}
      onClose={() => setGuestAction(undefined)} onSaved={() => {
        setGuestAction(undefined)
        setMessage({ text: 'Đã lưu hồ sơ lưu trú.' })
        setPage(0)
        refresh()
      }} />}
    {guestAction?.type === 'delete' && <ConfirmModal isOpen title="Xóa mềm hồ sơ lưu trú"
      description={`Hồ sơ ${guestAction.row.stayGuest?.fullName || 'đã chọn'} sẽ biến mất khỏi danh sách khách lưu trú và bị hủy trong hàng đợi. Dữ liệu gốc vẫn được lưu trong hệ thống.`}
      isLoading={action === 'delete'} onClose={() => { if (!lock.current) setGuestAction(undefined) }}
      onConfirm={deleteGuest} />}
    {exportOpen && !uncertainExport && <ExportDialog hotel={hotel} hotels={hotels} activeFilters={filters} selectHotel={selectHotel} busy={action === 'export'}
      close={() => { if (!lock.current) setExportOpen(false) }} confirm={value => void exportWorkbook(value)} />}
  </section>
}

export default function LodgingQueuePage() {
  const isChainAdmin = hasAnyRole(['CHAIN_ADMIN'])
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; hotels?: Hotel[]; error?: string }>()
  const [selectedId, setSelectedId] = useState<number>()
  const [exportOpen, setExportOpen] = useState(false)
  const result = loaded?.version === version ? loaded : undefined
  const hotel = isChainAdmin ? result?.hotels?.find(item => item.id === selectedId) : result?.hotels?.[0]

  useEffect(() => {
    const request = new AbortController()
    void loadLodgingHotels(isChainAdmin, request.signal).then(
      hotels => {
        if (!request.signal.aborted) {
          setLoaded({ version, hotels, error: hotels.length ? undefined
            : isChainAdmin ? 'Chưa có khách sạn trong danh mục.' : 'Tài khoản chưa được gán khách sạn hợp lệ.' })
          if (isChainAdmin && hotels.length > 0) {
            setSelectedId(prev => prev ?? hotels[0].id)
          }
        }
      },
      error => {
        if (!request.signal.aborted) setLoaded({ version, error: [403, 404].includes(getErrorStatus(error) ?? 0)
          ? 'Không xác định được khách sạn được cấp quyền. Liên hệ quản trị viên.'
          : 'Không thể tải danh sách khách sạn.' })
      },
    )
    return () => request.abort()
  }, [isChainAdmin, version])

  return <div className="space-y-5">
    <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-neutral-200 bg-white p-5 shadow-2xs">
      <div className="flex items-start gap-3.5">
        <div className="w-11 h-11 rounded-xl bg-red-600 text-white flex items-center justify-center shrink-0 shadow-xs">
          <ShieldCheck className="w-6 h-6" />
        </div>
        <div>
          <h1 className="text-xl md:text-2xl font-bold text-neutral-900">Khai báo lưu trú (BCA)</h1>
          <p className="mt-0.5 text-xs md:text-sm text-neutral-600">
            Theo dõi hồ sơ tạm trú, bổ sung thiếu sót theo chuẩn Bộ Công An và xuất Excel đối soát.
          </p>
        </div>
      </div>

      {!!result?.hotels?.length && (
        isChainAdmin ? (
          <div className="w-full sm:w-72">
            <label htmlFor="lodging-hotel-selector" className="block text-[11px] font-bold uppercase tracking-wider text-neutral-500 mb-1">
              Cơ sở lưu trú
            </label>
            <select
              id="lodging-hotel-selector"
              className={selectStyle}
              value={selectedId ?? ''}
              onChange={e => setSelectedId(Number(e.target.value) || undefined)}
            >
              {result.hotels.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select>
          </div>
        ) : (
          <div className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl bg-neutral-100 border border-neutral-200 text-sm">
            <Building2 className="w-4 h-4 text-red-600" />
            <span className="font-semibold text-neutral-800">{hotel?.name}</span>
          </div>
        )
      )}
    </header>

    {!result && (
      <div role="status" className="p-6 rounded-2xl border border-neutral-200 bg-white text-sm text-neutral-500 flex items-center gap-2">
        <RefreshCw className="w-4 h-4 animate-spin text-red-600" />
        Đang tải danh sách khách sạn...
      </div>
    )}
    {result?.error && <div className={panel}><p role="alert" className="text-sm text-red-700">{result.error}</p>
      <Button variant="outline" onClick={() => setVersion(value => value + 1)}>Thử lại</Button></div>}

    {hotel && <Queue key={hotel.id} hotel={hotel} hotels={isChainAdmin ? result?.hotels : undefined}
      exportOpen={exportOpen} setExportOpen={setExportOpen} selectHotel={id => {
        setSelectedId(id)
        if (sessionStorage.getItem('lodging-export-pending:' + id) === '1') setExportOpen(false)
      }} />}
  </div>
}
