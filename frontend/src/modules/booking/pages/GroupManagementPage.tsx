import React, { useState, useEffect, useCallback } from 'react';
import {
  Users,
  Search,
  Plus,
  FileSpreadsheet,
  Calendar,
  DollarSign,
  BedDouble,
  RotateCcw,
  Eye,
  ChevronLeft,
  ChevronRight,
  Filter,
  Building2,
  Receipt,
  Upload,
  ArrowRight,
} from 'lucide-react';
import { groupBookingService } from '../services/groupBooking.service';
import { hotelService } from '../../organization/services/hotel.service';
import type {
  GroupContractResponse,
  GroupContractStatus,
  GroupContractCreateRequest,
  GroupInquiryResponse,
} from '../types/groupBooking.types';
import { GroupCreateContractModal } from '../components/GroupCreateContractModal';
import { GroupDetailDrawer } from '../components/GroupDetailDrawer';
import { Select } from '../../../core/components/ui/Select';
import { ToastContainer, type ToastMessage } from '../../../core/components/ui/Toast';
import { MasterFolioModal } from '../../finance/components/MasterFolioModal';
import { RoomingListImportModal } from '../components/RoomingListImportModal';

export const GroupManagementPage: React.FC = () => {
  const [contracts, setContracts] = useState<GroupContractResponse[]>([]);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const showToast = useCallback((type: 'success' | 'error', message: string, title?: string) => {
    setToasts((prev) => [...prev, { id: Date.now() + Math.random(), type, title, message }]);
  }, []);

  const dismissToast = useCallback((id: number) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);
  const [isLoading, setIsLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [totalElements, setTotalElements] = useState(0);

  // Filters
  const [keyword, setKeyword] = useState('');
  const [statusFilter, setStatusFilter] = useState<GroupContractStatus | 'ALL'>('ALL');
  const [hotelFilter, setHotelFilter] = useState<number>(0);
  const [hotelList, setHotelList] = useState<{ id: number; name: string }[]>([]);
  const [isHotelsLoading, setIsHotelsLoading] = useState(false);
  const [hasLoadedHotels, setHasLoadedHotels] = useState(false);

  // Modals & Drawers
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [selectedContract, setSelectedContract] = useState<GroupContractResponse | null>(null);
  const [isDrawerOpen, setIsDrawerOpen] = useState(false);
  const [selectedMasterFolioContractId, setSelectedMasterFolioContractId] = useState<number | null>(null);
  const [isImportModalOpen, setIsImportModalOpen] = useState(false);
  const [selectedImportContract, setSelectedImportContract] = useState<GroupContractResponse | null>(null);
  const [isExporting, setIsExporting] = useState(false);

  // Tab State: Contracts vs Inquiry Inbox
  const [mainTab, setMainTab] = useState<'CONTRACTS' | 'INQUIRIES'>('CONTRACTS');
  const [inquiries, setInquiries] = useState<GroupInquiryResponse[]>([]);
  const [inquiryPage, setInquiryPage] = useState(0);
  const [inquiryTotalPages, setInquiryTotalPages] = useState(1);
  const [inquiryTotalElements, setInquiryTotalElements] = useState(0);
  const [isLoadingInquiries, setIsLoadingInquiries] = useState(false);
  const [prefillInquiry, setPrefillInquiry] = useState<GroupInquiryResponse | null>(null);

  const loadInquiries = useCallback(async (targetPage = 0) => {
    setIsLoadingInquiries(true);
    try {
      const res = await groupBookingService.filterInquiries({
        page: targetPage,
        pageSize: 10,
        sortBy: 'id',
        sortDirection: 'DESC',
      });
      if (res.result) {
        setInquiries(res.result.content || []);
        setInquiryTotalPages(res.result.totalPages || 1);
        setInquiryTotalElements(res.result.totalElements || 0);
        setInquiryPage(res.result.pageNumber || 0);
      }
    } catch (err: unknown) {
      console.warn('Lỗi khi tải danh sách yêu cầu báo giá:', err);
      setInquiries([]);
    } finally {
      setIsLoadingInquiries(false);
    }
  }, []);

  const handleRejectInquiry = async (inquiryId: number) => {
    const reason = prompt('Vui lòng nhập lý do từ chối yêu cầu báo giá:');
    if (!reason || !reason.trim()) return;

    try {
      await groupBookingService.rejectInquiry(inquiryId, reason.trim());
      showToast('success', 'Đã từ chối yêu cầu báo giá thành công.');
      await loadInquiries(inquiryPage);
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể từ chối yêu cầu báo giá.';
      showToast('error', msg, 'Không thể từ chối');
    }
  };

  // Lazy fetch hotel list when user opens the hotel Select dropdown
  const handleOpenHotelSelect = useCallback(async () => {
    if (hasLoadedHotels || isHotelsLoading) return;
    setIsHotelsLoading(true);
    try {
      const res = await hotelService.filter({ page: 0, pageSize: 50 });
      const list = (res.result?.content || []).map((h) => ({
        id: h.id,
        name: h.name || `Khách sạn #${h.id}`,
      }));
      setHotelList(list);
      setHasLoadedHotels(true);
    } catch (err: unknown) {
      console.warn('Lỗi khi tải danh sách khách sạn:', err);
    } finally {
      setIsHotelsLoading(false);
    }
  }, [hasLoadedHotels, isHotelsLoading]);

  const loadData = useCallback(
    async (
      targetPage = 0,
      customKeyword = keyword,
      customStatus = statusFilter,
      customHotel = hotelFilter
    ) => {
      setIsLoading(true);
      try {
        const res = await groupBookingService.filter({
          keyword: customKeyword.trim() || undefined,
          status: customStatus !== 'ALL' ? customStatus : undefined,
          hotelId: customHotel ? Number(customHotel) : undefined,
          page: targetPage,
          pageSize: 10,
          sortBy: 'id',
          sortDirection: 'DESC',
        });

        const pageData = res.result;
        setContracts(pageData?.content || []);
        setTotalPages(pageData?.totalPages || 1);
        setTotalElements(pageData?.totalElements || 0);
        setPage(pageData?.pageNumber || 0);
      } catch (err: unknown) {
        console.error('Lỗi khi tải danh sách hợp đồng đoàn từ API:', err);
        setContracts([]);
      } finally {
        setIsLoading(false);
      }
    },
    [keyword, statusFilter, hotelFilter]
  );

  useEffect(() => {
    let ignore = false;
    Promise.resolve().then(() => {
      if (!ignore) {
        loadData(0, '', 'ALL', 0);
      }
    });
    return () => {
      ignore = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    loadData(0, keyword, statusFilter, hotelFilter);
  };

  const handleResetFilter = () => {
    setKeyword('');
    setStatusFilter('ALL');
    setHotelFilter(0);
    loadData(0, '', 'ALL', 0);
  };

  const handleCreateSubmit = async (dto: GroupContractCreateRequest, staffId?: number) => {
    const res = await groupBookingService.create(dto, staffId);
    const contractNum = res.result?.contractNumber;
    showToast(
      'success',
      contractNum
        ? `Hợp đồng ${contractNum} đã được tạo và giữ phòng tạm thời.`
        : 'Tạo hợp đồng khách đoàn thành công! Khối phòng đã được giữ chỗ.',
      'Tạo hợp đồng thành công'
    );
    setMainTab('CONTRACTS');
    await Promise.all([loadData(0), loadInquiries(inquiryPage)]);
  };

  const handleRefreshDetail = async () => {
    if (selectedContract) {
      const updated = await groupBookingService.getById(selectedContract.id);
      if (updated.result) {
        setSelectedContract(updated.result);
      }
    }
    await loadData(page);
  };

  const handleExportExcel = async () => {
    const today = new Date().toISOString().slice(0, 10).replace(/-/g, '');
    const suggestedFileName = `Bao_Cao_Hop_Dong_Doan_${today}.xlsx`;

    type NativeFileHandle = {
      createWritable: () => Promise<{
        write: (data: Blob) => Promise<void>;
        close: () => Promise<void>;
      }>;
    };

    let fileHandle: NativeFileHandle | null = null;

    // 1. Mở cửa sổ Save As nếu trình duyệt hỗ trợ File System Access API (Chrome, Edge)
    const windowWithPicker = window as unknown as {
      showSaveFilePicker?: (options?: {
        suggestedName?: string;
        types?: Array<{
          description?: string;
          accept: Record<string, string[]>;
        }>;
      }) => Promise<NativeFileHandle>;
    };

    if (typeof windowWithPicker.showSaveFilePicker === 'function') {
      try {
        fileHandle = await windowWithPicker.showSaveFilePicker({
          suggestedName: suggestedFileName,
          types: [
            {
              description: 'Sổ làm việc Excel (*.xlsx)',
              accept: {
                'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': ['.xlsx'],
              },
            },
          ],
        });
      } catch (pickerErr: unknown) {
        // Người dùng nhấn Cancel / Hủy trong cửa sổ chọn đường dẫn lưu
        if (
          pickerErr &&
          typeof pickerErr === 'object' &&
          'name' in pickerErr &&
          pickerErr.name === 'AbortError'
        ) {
          return;
        }
        console.warn('Không thể mở cửa sổ chọn nơi lưu file qua File System Access API, chuyển sang phương thức tải tiêu chuẩn:', pickerErr);
      }
    }

    setIsExporting(true);
    try {
      const blob = await groupBookingService.exportExcel({
        keyword: keyword.trim() || undefined,
        status: statusFilter !== 'ALL' ? statusFilter : undefined,
        hotelId: hotelFilter ? Number(hotelFilter) : undefined,
        sortBy: 'id',
        sortDirection: 'DESC',
      });

      if (fileHandle) {
        // Ghi trực tiếp vào file tại đúng đường dẫn người dùng đã chọn
        const writable = await fileHandle.createWritable();
        await writable.write(blob);
        await writable.close();
      } else {
        // Fallback tự động tải cho trình duyệt không hỗ trợ File System Access API
        const url = window.URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.setAttribute('download', suggestedFileName);
        document.body.appendChild(link);
        link.click();
        link.parentNode?.removeChild(link);
        window.URL.revokeObjectURL(url);
      }
    } catch (err: unknown) {
      console.error('Lỗi khi xuất file Excel báo cáo hợp đồng đoàn:', err);
      const message = err instanceof Error ? err.message : 'Không thể xuất file Excel. Vui lòng thử lại sau.';
      showToast('error', message, 'Lỗi xuất Excel');
    } finally {
      setIsExporting(false);
    }
  };

  // Stats computed from current page/total
  const totalRoomsBlocked = contracts.reduce((acc, c) => acc + (c.totalRooms || 0), 0);
  const totalDepositReceived = contracts.reduce(
    (acc, c) => acc + (Number(c.depositPaidAmount) || 0),
    0
  );

  return (
    <div className="space-y-6">
      {/* 1. Header & Title Block */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-neutral-900 tracking-tight flex items-center gap-2.5">
            <span>Quản Lý Khách Đoàn</span>
          </h1>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-neutral-300 hover:bg-neutral-100 rounded-lg text-xs font-bold text-neutral-700 shadow-2xs transition-colors cursor-pointer"
            onClick={() => {
              setSelectedImportContract(null);
              setIsImportModalOpen(true);
            }}
            title="Nhập danh sách khách đoàn từ file Excel Rooming List"
          >
            <Upload className="w-3.5 h-3.5 text-blue-600" />
            <span>Import</span>
          </button>
          <button
            type="button"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-neutral-300 hover:bg-neutral-100 rounded-lg text-xs font-bold text-neutral-700 shadow-2xs transition-colors cursor-pointer"
            disabled={isExporting}
            onClick={handleExportExcel}
            title="Xuất báo cáo danh sách hợp đồng đoàn ra tệp Excel (.xlsx)"
          >
            <FileSpreadsheet className={`w-3.5 h-3.5 ${isExporting ? 'animate-spin text-neutral-400' : 'text-green-600'}`} />
            <span>{isExporting ? 'Đang xuất...' : 'Export'}</span>
          </button>
          <button
            type="button"
            onClick={() => loadData(page)}
            disabled={isLoading}
            className="p-2.5 rounded-xl border border-neutral-300 hover:bg-neutral-100 text-neutral-700 transition-colors shadow-2xs cursor-pointer disabled:opacity-50"
            title="Tải lại dữ liệu"
          >
            <RotateCcw className={`w-5 h-5 ${isLoading ? 'animate-spin text-red-600' : ''}`} />
          </button>
          <button
            type="button"
            onClick={() => setIsCreateOpen(true)}
            className="h-11 px-5 bg-red-600 hover:bg-red-700 text-white rounded-xl font-bold text-xs uppercase tracking-wider transition-colors shadow-xs flex items-center gap-2 cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            Tạo Hợp Đồng
          </button>
        </div>
      </div>

      {/* Navigation Tab Switcher */}
      <div className="flex items-center gap-2 border-b border-neutral-200 pb-3">
        <button
          type="button"
          onClick={() => setMainTab('CONTRACTS')}
          className={`px-4 py-2 text-xs font-bold rounded-xl transition-all cursor-pointer flex items-center gap-2 ${
            mainTab === 'CONTRACTS'
              ? 'bg-neutral-900 text-white shadow-xs'
              : 'text-neutral-600 hover:text-neutral-900 bg-neutral-100 hover:bg-neutral-200'
          }`}
        >
          <Building2 className="w-4 h-4" />
          <span>Hợp Đồng Khách Đoàn ({totalElements})</span>
        </button>
        <button
          type="button"
          onClick={() => {
            setMainTab('INQUIRIES');
            if (inquiries.length === 0) void loadInquiries(0);
          }}
          className={`px-4 py-2 text-xs font-bold rounded-xl transition-all cursor-pointer flex items-center gap-2 ${
            mainTab === 'INQUIRIES'
              ? 'bg-red-600 text-white shadow-xs'
              : 'text-neutral-600 hover:text-red-600 bg-neutral-100 hover:bg-neutral-200'
          }`}
        >
          <Receipt className="w-4 h-4" />
          <span>Yêu Cầu Báo Giá Trực Tuyến (Inquiry Inbox)</span>
          {inquiryTotalElements > 0 && (
            <span className="px-1.5 py-0.5 rounded-full bg-white text-red-600 text-[10px] font-black">
              {inquiryTotalElements}
            </span>
          )}
        </button>
      </div>

      {mainTab === 'CONTRACTS' ? (
        <>
          {/* Stats Cards */}
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <div className="bg-white border border-neutral-200 rounded-2xl p-4 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-red-50 text-red-600 flex items-center justify-center font-bold">
            <Users className="w-6 h-6" />
          </div>
          <div>
            <span className="text-xs font-bold text-neutral-500 uppercase">Tổng số đoàn</span>
            <div className="text-xl font-black text-neutral-900 mt-0.5">
              {totalElements}
            </div>
          </div>
        </div>

        <div className="bg-white border border-neutral-200 rounded-2xl p-4 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center font-bold">
            <BedDouble className="w-6 h-6" />
          </div>
          <div>
            <span className="text-xs font-bold text-neutral-500 uppercase">Khối phòng đang block</span>
            <div className="text-xl font-black text-neutral-900 mt-0.5">
              {totalRoomsBlocked}
            </div>
          </div>
        </div>

        <div className="bg-white border border-neutral-200 rounded-2xl p-4 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-green-50 text-green-600 flex items-center justify-center font-bold">
            <DollarSign className="w-6 h-6" />
          </div>
          <div>
            <span className="text-xs font-bold text-neutral-500 uppercase">Cọc thực nhận</span>
            <div className="text-xl font-black text-green-600 mt-0.5">
              {totalDepositReceived.toLocaleString('vi-VN')} đ
            </div>
          </div>
        </div>
      </div>

      {/* 2. Standard 3-Row Layout: Row 1 Filter Bar */}
      <div className="bg-white border border-neutral-200 rounded-2xl p-4 shadow-xs">
        <form onSubmit={handleSearchSubmit} className="grid grid-cols-1 md:grid-cols-12 gap-3 items-center">
          <div className="md:col-span-5 relative">
            <Search className="w-4 h-4 absolute left-3.5 top-1/2 -translate-y-1/2 text-neutral-400" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => {
                const nextVal = e.target.value;
                setKeyword(nextVal);
                if (nextVal === '') {
                  loadData(0, '', statusFilter, hotelFilter);
                }
              }}
              placeholder="Tìm theo mã hợp đồng, tên đoàn, công ty..."
              className="w-full h-11 pl-10 pr-3 bg-neutral-50 border border-neutral-300 rounded-xl text-xs font-medium focus:ring-2 focus:ring-red-500 focus:bg-white focus:outline-none"
            />
          </div>

          <div className="md:col-span-3">
            <Select<GroupContractStatus | 'ALL'>
              value={statusFilter}
              onChange={(val) => {
                setStatusFilter(val);
                loadData(0, keyword, val, hotelFilter);
              }}
              options={[
                { value: 'ALL', label: 'Tất cả trạng thái' },
                { value: 'TENTATIVE', label: 'Giữ chỗ', badge: 'Chờ cọc' },
                { value: 'DEPOSIT_PAID', label: 'Đã cọc', badge: 'Đã cọc' },
                { value: 'ROOMING_LIST_ATTACHED', label: 'Đã nộp danh sách' },
                { value: 'IN_HOUSE', label: 'Đang lưu trú' },
                { value: 'SETTLED', label: 'Đã quyết toán' },
                { value: 'CANCELLED', label: 'Đã hủy' },
              ]}
              prefixIcon={<Filter className="w-4 h-4 text-neutral-400" />}
            />
          </div>

          <div className="md:col-span-2">
            <Select<number>
              value={hotelFilter}
              onChange={(val) => {
                setHotelFilter(val);
                loadData(0, keyword, statusFilter, val);
              }}
              onOpen={handleOpenHotelSelect}
              isLoading={isHotelsLoading}
              options={[
                { value: 0, label: 'Tất cả cơ sở' },
                ...hotelList.map((h) => ({
                  value: h.id,
                  label: h.name,
                })),
              ]}
              prefixIcon={<Building2 className="w-4 h-4 text-neutral-400" />}
            />
          </div>

          <div className="md:col-span-2 flex items-center gap-2">
            <button
              type="submit"
              className="flex-1 h-11 bg-neutral-900 hover:bg-black text-white rounded-xl text-xs font-bold uppercase transition-colors cursor-pointer flex items-center justify-center gap-1"
            >
              Lọc
            </button>
            <button
              type="button"
              onClick={handleResetFilter}
              className="h-11 px-3 bg-white border border-neutral-300 hover:bg-neutral-100 text-neutral-700 rounded-xl text-xs font-bold transition-colors cursor-pointer flex items-center justify-center gap-1.5 shadow-2xs"
              title="Xóa bộ lọc và làm mới dữ liệu"
            >
              <RotateCcw className="w-3.5 h-3.5 text-neutral-500" />
              <span className="hidden xl:inline">Làm mới</span>
            </button>
          </div>
        </form>
      </div>

      {/* 3. Row 2 & 3: Table and Action Toolbar */}
      <div className="bg-white border border-neutral-200 rounded-2xl shadow-xs overflow-hidden">

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead className="bg-neutral-50 text-neutral-600 font-black border-b border-neutral-200 uppercase tracking-wider text-[11px]">
              <tr>
                <th className="p-3.5">Mã Hợp Đồng & Đoàn</th>
                <th className="p-3.5">Lịch Lưu Trú</th>
                <th className="p-3.5 text-center">Hạn Cọc / Cut-off</th>
                <th className="p-3.5 text-center">Phòng Block</th>
                <th className="p-3.5 text-right">Tổng Tiền & Cọc (50%)</th>
                <th className="p-3.5 text-center">Trạng Thái</th>
                <th className="p-3.5 text-right">Thao Tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-200">
              {isLoading ? (
                <tr>
                  <td colSpan={7} className="p-12 text-center text-neutral-400 font-medium">
                    Đang gọi API Backend tải danh sách hợp đồng đoàn...
                  </td>
                </tr>
              ) : contracts.length === 0 ? (
                <tr>
                  <td colSpan={7} className="p-12 text-center text-neutral-500 font-medium">
                    {keyword || statusFilter !== 'ALL' || hotelFilter !== 0 ? (
                      <div className="flex flex-col items-center justify-center gap-2">
                        <span>Không tìm thấy hợp đồng đoàn nào phù hợp với bộ lọc hiện tại.</span>
                        <button
                          type="button"
                          onClick={handleResetFilter}
                          className="px-3 py-1.5 text-xs text-red-600 font-bold hover:underline cursor-pointer"
                        >
                          Xóa bộ lọc & xem tất cả
                        </button>
                      </div>
                    ) : (
                      'Chưa có hợp đồng đoàn nào được tạo trên hệ thống.'
                    )}
                  </td>
                </tr>
              ) : (
                contracts.map((c) => {
                  const depositPercent =
                    c.depositAmount > 0
                      ? Math.min(100, Math.round((c.depositPaidAmount / c.depositAmount) * 100))
                      : 0;
                  const nowDate = new Date();
                  const isDepositExpired =
                    c.status === 'TENTATIVE' &&
                    Boolean(c.depositDueDate && new Date(c.depositDueDate) < nowDate);
                  const isCutoffPassed =
                    (c.status === 'DEPOSIT_PAID' || c.status === 'ROOMING_LIST_ATTACHED') &&
                    Boolean(c.cutoffDate && new Date(c.cutoffDate) < nowDate);
                  const primaryDeadline =
                    c.status === 'TENTATIVE'
                      ? c.depositDueDate || c.cutoffDate
                      : c.cutoffDate || c.depositDueDate;
                  const showWarning = isDepositExpired || isCutoffPassed;

                  return (
                    <tr key={c.id} className="hover:bg-neutral-50/70 transition-colors">
                      {/* Mã HĐ & Tên đoàn */}
                      <td className="p-3.5">
                        <span className="font-mono font-bold text-red-600 text-[11px] block">
                          {c.contractNumber}
                        </span>
                        <span className="font-bold text-neutral-900 text-sm block mt-0.5">
                          {c.groupName}
                        </span>
                        <span className="text-[11px] text-neutral-500 block">
                          {c.companyName || 'Khách đoàn B2B'} • MST: {c.companyTaxCode}
                        </span>
                      </td>

                      {/* Lịch lưu trú */}
                      <td className="p-3.5 text-neutral-700">
                        <div className="font-semibold flex items-center gap-1.5">
                          <Calendar className="w-3.5 h-3.5 text-neutral-400 shrink-0" />
                          <span>{c.checkInDate}</span>
                          <span className="text-neutral-400">➔</span>
                          <span>{c.checkOutDate}</span>
                        </div>
                        <span className="text-[11px] text-neutral-400 block mt-0.5">
                          {c.hotelName || `Khách sạn #${c.hotelId}`}
                        </span>
                      </td>

                      {/* Hạn cọc / Cut-off */}
                      <td className="p-3.5 text-center">
                        <span
                          className={`inline-block font-mono font-bold text-xs px-2.5 py-1 rounded-lg ${showWarning
                            ? 'bg-red-100 text-red-700 border border-red-300'
                            : 'bg-neutral-100 text-neutral-800'
                            }`}
                        >
                          {primaryDeadline
                            ? new Date(primaryDeadline).toLocaleDateString('vi-VN')
                            : '3 ngày'}
                        </span>
                        {c.status === 'TENTATIVE' && c.cutoffDate && (
                          <span className="text-[10px] font-medium text-neutral-500 block mt-0.5">
                            Cut-off: {new Date(c.cutoffDate).toLocaleDateString('vi-VN')}
                          </span>
                        )}
                        {isDepositExpired && (
                          <span className="text-[10px] font-bold text-red-600 block mt-0.5 whitespace-nowrap">
                            Quá hạn giữ chỗ
                          </span>
                        )}
                        {isCutoffPassed && (
                          <span className="text-[10px] font-bold text-red-600 block mt-0.5 whitespace-nowrap">
                            Quá hạn Cut-off
                          </span>
                        )}
                      </td>

                      {/* Room Block */}
                      <td className="p-3.5 text-center">
                        <span className="font-black text-neutral-900 text-sm">
                          {c.totalRooms} phòng
                        </span>
                        <span className="block text-[11px] text-neutral-500">
                          {c.totalGuests} khách
                        </span>
                      </td>

                      {/* Cọc 50% & Tổng tiền */}
                      <td className="p-3.5 text-right">
                        <div className="font-bold text-neutral-900">
                          {Number(c.totalContractValue).toLocaleString('vi-VN')} đ
                        </div>
                        <div className="text-[11px] text-neutral-500 flex items-center justify-end gap-1 mt-0.5">
                          <span>Cọc:</span>
                          <span
                            className={`font-bold ${c.depositPaidAmount >= c.depositAmount
                              ? 'text-green-600'
                              : 'text-red-600'
                              }`}
                          >
                            {Number(c.depositPaidAmount).toLocaleString('vi-VN')} đ ({depositPercent}%)
                          </span>
                        </div>
                      </td>

                      {/* Trạng thái */}
                      <td className="p-3.5 text-center">
                        <span
                          className={`inline-block px-2.5 py-1 rounded-lg text-[11px] font-bold uppercase whitespace-nowrap ${c.status === 'DEPOSIT_PAID' || c.status === 'ROOMING_LIST_ATTACHED'
                            ? 'bg-green-100 text-green-700'
                            : c.status === 'TENTATIVE'
                              ? 'bg-amber-100 text-amber-800'
                              : c.status === 'IN_HOUSE'
                                ? 'bg-blue-100 text-blue-700'
                                : c.status === 'NO_SHOW'
                                  ? 'bg-neutral-800 text-white'
                                  : c.status === 'SETTLED' || c.status === 'COMPLETED'
                                    ? 'bg-emerald-100 text-emerald-800'
                                    : c.status === 'CANCELLED' || c.status === 'CANCELLED_NO_DEPOSIT'
                                      ? 'bg-red-100 text-red-700'
                                      : 'bg-neutral-200 text-neutral-700'
                            }`}
                        >
                          {c.status === 'DEPOSIT_PAID'
                            ? 'Đã cọc 50%'
                            : c.status === 'TENTATIVE'
                              ? 'Giữ chỗ 3 ngày'
                              : c.status === 'ROOMING_LIST_ATTACHED'
                                ? 'Đã nộp danh sách'
                                : c.status === 'IN_HOUSE'
                                  ? 'Đang ở'
                                  : c.status === 'NO_SHOW'
                                    ? 'Vắng mặt (No-Show)'
                                    : c.status === 'SETTLED'
                                      ? 'Đã quyết toán'
                                      : c.status === 'COMPLETED'
                                        ? 'Hoàn thành'
                                        : c.status === 'CANCELLED_NO_DEPOSIT'
                                          ? 'Hủy (Quá hạn cọc)'
                                          : c.status === 'CANCELLED'
                                            ? 'Đã hủy'
                                            : c.status}
                        </span>
                      </td>

                      {/* Thao tác */}
                      <td className="p-3.5 text-right">
                        <div className="flex items-center justify-end gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setSelectedImportContract(c);
                              setIsImportModalOpen(true);
                            }}
                            title="Nhập danh sách khách đoàn (Excel Rooming List)"
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-blue-50 hover:bg-blue-100 text-blue-700 font-bold text-xs transition-colors cursor-pointer"
                          >
                            <Upload className="w-3.5 h-3.5 text-blue-600" />
                            <span>Import</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => setSelectedMasterFolioContractId(c.id)}
                            title="Mở Sổ Cái Master Folio & Quyết toán"
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-red-50 hover:bg-red-100 text-red-700 font-bold text-xs transition-colors cursor-pointer"
                          >
                            <Receipt className="w-3.5 h-3.5 text-red-600" />
                            <span>Master Folio</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setSelectedContract(c);
                              setIsDrawerOpen(true);
                            }}
                            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-neutral-100 hover:bg-neutral-200 text-neutral-800 font-bold text-xs transition-colors cursor-pointer"
                          >
                            <Eye className="w-3.5 h-3.5 text-neutral-600" />
                            <span>Chi tiết</span>
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination Bar */}
        {totalPages > 1 && (
          <div className="px-5 py-3 border-t border-neutral-200 flex items-center justify-between text-xs">
            <span className="text-neutral-500 font-medium">
              Trang {page + 1} / {totalPages} (Tổng cộng {totalElements} hợp đồng)
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => loadData(Math.max(0, page - 1))}
                disabled={page === 0}
                className="p-1.5 rounded-lg border border-neutral-300 hover:bg-neutral-100 disabled:opacity-40 cursor-pointer"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={() => loadData(Math.min(totalPages - 1, page + 1))}
                disabled={page >= totalPages - 1}
                className="p-1.5 rounded-lg border border-neutral-300 hover:bg-neutral-100 disabled:opacity-40 cursor-pointer"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>
          </div>
        )}
      </div>
      </>
      ) : (
        /* INQUIRIES INBOX TAB */
        <div className="bg-white border border-neutral-200 rounded-2xl shadow-xs overflow-hidden">
          <div className="p-4 bg-neutral-50 border-b border-neutral-200 flex items-center justify-between">
            <div>
              <h3 className="text-sm font-bold text-neutral-900 flex items-center gap-2">
                <Receipt className="w-4 h-4 text-red-600" />
                <span>Hộp Thư Yêu Cầu Báo Giá Đoàn (B2B Portal Inquiries)</span>
              </h3>
              <p className="text-xs text-neutral-500 mt-0.5">
                Các yêu cầu từ 6 phòng trở lên gửi từ cổng khách hàng trực tuyến. Sales Staff có thể duyệt tạo Hợp đồng giữ chỗ 3 ngày hoặc Từ chối.
              </p>
            </div>
            <button
              type="button"
              onClick={() => loadInquiries(inquiryPage)}
              disabled={isLoadingInquiries}
              className="p-2 rounded-xl border border-neutral-300 hover:bg-neutral-100 text-neutral-700 transition-colors shadow-2xs cursor-pointer disabled:opacity-50"
              title="Tải lại hộp thư"
            >
              <RotateCcw className={`w-4 h-4 ${isLoadingInquiries ? 'animate-spin text-red-600' : ''}`} />
            </button>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-neutral-900 text-white font-black uppercase tracking-wider text-[11px]">
                <tr>
                  <th className="p-3.5">Mã yêu cầu</th>
                  <th className="p-3.5">Công ty / Người liên hệ</th>
                  <th className="p-3.5">Khách sạn</th>
                  <th className="p-3.5">Thời gian lưu trú</th>
                  <th className="p-3.5 text-center">Quy mô</th>
                  <th className="p-3.5 text-right">Ngân sách dự kiến</th>
                  <th className="p-3.5 text-center">Trạng thái</th>
                  <th className="p-3.5 text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-200">
                {isLoadingInquiries ? (
                  <tr>
                    <td colSpan={8} className="p-12 text-center text-neutral-400 font-medium">
                      Đang tải danh sách yêu cầu báo giá...
                    </td>
                  </tr>
                ) : inquiries.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="p-12 text-center text-neutral-400 font-medium">
                      Hộp thư báo giá hiện đang trống. Chưa có yêu cầu đoàn nào được gửi từ cổng trực tuyến.
                    </td>
                  </tr>
                ) : (
                  inquiries.map((inq) => (
                    <tr key={inq.id} className="hover:bg-neutral-50/70 transition-colors">
                      <td className="p-3.5 font-mono font-bold text-neutral-900 whitespace-nowrap">
                        {inq.inquiryNumber}
                      </td>
                      <td className="p-3.5 min-w-[180px]">
                        <div className="font-bold text-neutral-900">{inq.companyName}</div>
                        <div className="text-[11px] text-neutral-500">
                          LH: {inq.contactName} ({inq.contactPhone})
                        </div>
                      </td>
                      <td className="p-3.5 font-medium text-neutral-700 min-w-[150px]">
                        {inq.hotelName || `Khách sạn #${inq.hotelId}`}
                      </td>
                      <td className="p-3.5 whitespace-nowrap">
                        <div className="font-medium text-neutral-800 tabular-nums">
                          {inq.checkInDate.split('-').reverse().join('/')} → {inq.checkOutDate.split('-').reverse().join('/')}
                        </div>
                      </td>
                      <td className="p-3.5 text-center min-w-[150px]">
                        <span className="font-bold text-red-600 whitespace-nowrap">{inq.totalRooms} phòng</span>
                        <span className="text-[11px] text-neutral-500 block whitespace-nowrap">
                          ({inq.totalGuests} khách
                          {inq.adultsCount != null
                            ? `: ${inq.adultsCount} NL${inq.childrenCount ? `, ${inq.childrenCount} TE` : ''}${inq.infantsCount ? `, ${inq.infantsCount} EB` : ''}`
                            : ''}
                          )
                        </span>
                        {inq.requestedRoomTypes && inq.requestedRoomTypes.length > 0 && (
                          <span className="text-[10px] text-neutral-500 block mt-0.5">
                            {inq.requestedRoomTypes
                              .map((rt) => `${rt.roomTypeName || `#${rt.hotelRoomTypeId}`}: ${rt.requestedRooms}`)
                              .join(', ')}
                          </span>
                        )}
                      </td>
                      <td className="p-3.5 text-right font-semibold text-neutral-800 whitespace-nowrap tabular-nums">
                        {inq.estimatedBudget ? `${Number(inq.estimatedBudget).toLocaleString('vi-VN')} đ` : 'Chưa định'}
                      </td>
                      <td className="p-3.5 text-center whitespace-nowrap">
                        <span
                          className={`inline-block whitespace-nowrap px-2.5 py-1 text-[11px] font-bold rounded-full ${
                            inq.status === 'PENDING'
                              ? 'bg-amber-100 text-amber-800 border border-amber-200'
                              : inq.status === 'QUOTED'
                              ? 'bg-blue-100 text-blue-800 border border-blue-200'
                              : inq.status === 'CONVERTED'
                              ? 'bg-emerald-100 text-emerald-800 border border-emerald-200'
                              : inq.status === 'REJECTED'
                              ? 'bg-red-100 text-red-800 border border-red-200'
                              : 'bg-neutral-100 text-neutral-700'
                          }`}
                        >
                          {inq.status === 'PENDING'
                            ? 'Chờ xử lý'
                            : inq.status === 'QUOTED'
                            ? 'Đã báo giá (Chờ cọc)'
                            : inq.status === 'CONVERTED'
                            ? 'Đã chuyển hợp đồng'
                            : inq.status === 'REJECTED'
                            ? 'Đã từ chối'
                            : inq.status}
                        </span>
                      </td>
                      <td className="p-3.5 text-right whitespace-nowrap">
                        <div className="flex items-center justify-end gap-1.5">
                          {inq.status === 'PENDING' && (
                            <>
                              <button
                                type="button"
                                onClick={() => handleRejectInquiry(inq.id)}
                                className="px-2.5 py-1.5 rounded-lg border border-neutral-300 hover:bg-neutral-100 text-neutral-600 text-[11px] font-bold cursor-pointer transition-colors whitespace-nowrap"
                              >
                                Từ chối
                              </button>
                              <button
                                type="button"
                                onClick={() => {
                                  setPrefillInquiry(inq);
                                  setIsCreateOpen(true);
                                }}
                                className="px-3 py-1.5 rounded-lg bg-red-600 hover:bg-red-700 text-white text-[11px] font-bold cursor-pointer shadow-2xs flex items-center gap-1 transition-colors whitespace-nowrap"
                              >
                                <span>Lập Hợp Đồng</span>
                                <ArrowRight className="w-3.5 h-3.5 shrink-0" />
                              </button>
                            </>
                          )}
                          {(inq.status === 'QUOTED' || inq.status === 'CONVERTED') && inq.convertedContractNumber && (
                            <button
                              type="button"
                              onClick={() => setMainTab('CONTRACTS')}
                              className="text-[11px] font-mono text-emerald-700 hover:text-emerald-800 hover:underline font-bold whitespace-nowrap cursor-pointer"
                              title="Chuyển sang tab Hợp Đồng Khách Đoàn"
                            >
                              HĐ: {inq.convertedContractNumber}
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          {/* Pagination */}
          {inquiries.length > 0 && (
            <div className="px-5 py-3 border-t border-neutral-200 flex items-center justify-between text-xs">
              <span className="text-neutral-500 font-medium">
                Trang {inquiryPage + 1} / {inquiryTotalPages} (Tổng cộng {inquiryTotalElements} yêu cầu)
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => loadInquiries(Math.max(0, inquiryPage - 1))}
                  disabled={inquiryPage === 0}
                  className="p-1.5 rounded-lg border border-neutral-300 hover:bg-neutral-100 disabled:opacity-40 cursor-pointer"
                >
                  <ChevronLeft className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => loadInquiries(Math.min(inquiryTotalPages - 1, inquiryPage + 1))}
                  disabled={inquiryPage >= inquiryTotalPages - 1}
                  className="p-1.5 rounded-lg border border-neutral-300 hover:bg-neutral-100 disabled:opacity-40 cursor-pointer"
                >
                  <ChevronRight className="w-4 h-4" />
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Modals & Drawers */}
      {isCreateOpen && (
        <GroupCreateContractModal
          isOpen={isCreateOpen}
          onClose={() => {
            setIsCreateOpen(false);
            setPrefillInquiry(null);
          }}
          onSubmit={handleCreateSubmit}
          hotelList={hotelList}
          prefillInquiry={prefillInquiry}
        />
      )}

      <GroupDetailDrawer
        contract={selectedContract}
        isOpen={isDrawerOpen}
        onClose={() => setIsDrawerOpen(false)}
        onRefresh={handleRefreshDetail}
        onNotify={showToast}
      />

      {/* Sổ Cái Master Folio Modal */}
      {selectedMasterFolioContractId !== null && (
        <MasterFolioModal
          isOpen={true}
          onClose={() => setSelectedMasterFolioContractId(null)}
          contractId={selectedMasterFolioContractId}
        />
      )}

      {/* Modal Nhập danh sách khách đoàn (Excel Rooming List) */}
      {isImportModalOpen && (
        <RoomingListImportModal
          isOpen={isImportModalOpen}
          onClose={() => {
            setIsImportModalOpen(false);
            setSelectedImportContract(null);
          }}
          contract={selectedImportContract}
          onSuccess={() => {
            loadData(page);
          }}
        />
      )}

      <ToastContainer toasts={toasts} onDismiss={dismissToast} />
    </div>
  );
};
