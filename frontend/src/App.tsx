import { lazy, Suspense } from 'react'
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import ProtectedRoute from './core/components/auth/ProtectedRoute'
const AdminLayout = lazy(() => import('./core/components/layout/AdminLayout'))
const LoginPage = lazy(() => import('./modules/auth/pages/LoginPage'))
const RegionListPage = lazy(() => import('./modules/organization/pages/RegionListPage'))
const HotelListPage = lazy(() => import('./modules/organization/pages/HotelListPage'))
const RoomTypeListPage = lazy(() => import('./modules/inventory/pages/RoomTypeListPage'))
const RoomInstanceListPage = lazy(() => import('./modules/inventory/pages/RoomInstanceListPage'))
const RoomBedListPage = lazy(() => import('./modules/inventory/pages/RoomBedListPage'))
const RoomFeatureListPage = lazy(() => import('./modules/inventory/pages/RoomFeatureListPage'))
const HotelRoomTypeListPage = lazy(() => import('./modules/inventory/pages/HotelRoomTypeListPage'))
const HotelRoomTypeDetailPage = lazy(() => import('./modules/inventory/pages/HotelRoomTypeDetailPage'))
const HotelRoomTypeAllocationMatrixPage = lazy(() => import('./modules/inventory/pages/HotelRoomTypeAllocationMatrixPage'))
const PricingRuleListPage = lazy(() => import('./modules/pricing/pages/PricingRuleListPage'))
const PricingRuleTypeListPage = lazy(() => import('./modules/pricing/pages/PricingRuleTypeListPage'))
const CampaignListPage = lazy(() => import('./modules/pricing/pages/CampaignListPage'))
const DiscountRuleListPage = lazy(() => import('./modules/pricing/pages/DiscountRuleListPage'))
const DiscountRuleTypeListPage = lazy(() => import('./modules/pricing/pages/DiscountRuleTypeListPage'))
const TaxCategoryListPage = lazy(() => import('./modules/pricing/pages/TaxCategoryListPage'))
const VatRuleListPage = lazy(() => import('./modules/pricing/pages/VatRuleListPage'))
const HotelAgePolicyListPage = lazy(() => import('./modules/pricing/pages/HotelAgePolicyListPage'))
const HolidayCalendarListPage = lazy(() => import('./modules/pricing/pages/HolidayCalendarListPage'))
const SurchargeRuleListPage = lazy(() => import('./modules/pricing/pages/SurchargeRuleListPage'))
const VoucherListPage = lazy(() => import('./modules/pricing/pages/VoucherListPage'))
const BookingListPage = lazy(() => import('./modules/booking/pages/BookingListPage'))
const GroupBookingLookupPage = lazy(() => import('./modules/booking-portal/pages/GroupBookingLookupPage'))
const WalkInBookingPage = lazy(() => import('./modules/booking/pages/WalkInBookingPage'))
const RoomingListImportPage = lazy(() => import('./modules/booking/pages/RoomingListImportPage'))
const PolicyManagementPage = lazy(() => import('./modules/booking/pages/PolicyManagementPage'))
const GroupManagementPage = lazy(() => import('./modules/booking/pages/GroupManagementPage').then((m) => ({ default: m.GroupManagementPage })))
const LodgingQueuePage = lazy(() => import('./modules/operation/pages/LodgingQueuePage'))
const PayrollImportPage = lazy(() => import('./modules/finance/pages/PayrollImportPage'))
const FolioPaymentPage = lazy(() => import('./modules/finance/pages/FolioPaymentPage'))
const PaymentResultPage = lazy(() => import('./modules/finance/pages/PaymentResultPage'))
const MasterItemListPage = lazy(() => import('./modules/operation/pages/MasterItemListPage')
  .then((module) => ({ default: module.MasterItemListPage })))
const MenuListPage = lazy(() => import('./modules/operation/pages/MenuListPage')
  .then((module) => ({ default: module.MenuListPage })))
const RoomServiceOrderPage = lazy(() => import('./modules/operation/pages/RoomServiceOrderPage')
  .then((module) => ({ default: module.RoomServiceOrderPage })))
const HousekeepingPage = lazy(() => import('./modules/operation/pages/HousekeepingPage')
  .then((module) => ({ default: module.HousekeepingPage })))
const UtilityManagementPage = lazy(() => import('./modules/operation/pages/UtilityManagementPage'))
const NightAuditPage = lazy(() => import('./modules/operation/pages/NightAuditPage')
  .then((module) => ({ default: module.NightAuditPage })))
const SystemSchedulerListPage = lazy(() => import('./modules/operation/pages/SystemSchedulerListPage'))
const MediaManagementPage = lazy(() => import('./modules/media/pages/MediaManagementPage'))
const ManagementDashboard = lazy(() => import('./modules/dashboard/pages/ManagementDashboard')
  .then((module) => ({ default: module.ManagementDashboard })))
const SearchPage = lazy(() => import('./modules/booking-portal/pages/SearchPage'))
const CheckoutPage = lazy(() => import('./modules/booking-portal/pages/CheckoutPage'))
const MyBookingsPage = lazy(() => import('./modules/booking-portal/pages/MyBookingsPage'))
const RoomDetailsPage = lazy(() => import('./modules/booking-portal/pages/RoomDetailsPage'))
const PersonalizationPage = lazy(() => import('./modules/booking-portal/pages/PersonalizationPage'))
const PrivacyPage = lazy(() => import('./modules/booking-portal/pages/PrivacyPage'))
const OccupancyDemoPage = lazy(() => import('./modules/analytics/pages/OccupancyDemoPage'))
const OccupancyPage = lazy(() => import('./modules/analytics/pages/OccupancyPage'))
const UtilityDemoPage = lazy(() => import('./modules/analytics/pages/UtilityDemoPage'))
const GroupDemoPage = lazy(() => import('./modules/analytics/pages/GroupDemoPage'))
const DepartmentListPage = lazy(() => import('./modules/organization/pages/DepartmentListPage'))
const CompanyListPage = lazy(() => import('./modules/identity/pages/CompanyListPage'))
const GuestListPage = lazy(() => import('./modules/identity/pages/GuestListPage'))
const RoleListPage = lazy(() => import('./modules/identity/pages/RoleListPage'))
const StaffListPage = lazy(() => import('./modules/identity/pages/StaffListPage'))
const AuditLogListPage = lazy(() => import('./modules/identity/pages/AuditLogListPage'))

export function App() {
  return (
    <BrowserRouter>
      <Suspense fallback={
        <div role="status" className="min-h-screen flex items-center justify-center text-sm text-neutral-500">
          Đang tải trang...
        </div>
      }>
        <Routes>
          {/* Đăng nhập (công khai — không qua ProtectedRoute) */}
          <Route path="/login" element={<LoginPage />} />

          {/* Trang kết quả trả về từ cổng thanh toán (VNPay return / MoMo redirect) */}
          <Route path="/payment/result" element={<PaymentResultPage />} />

          {/* Customer-facing Public Booking Portal (công khai) */}
          <Route path="/" element={<Navigate to="/portal/search" replace />} />
          <Route path="/portal">
            <Route index element={<Navigate to="/portal/search" replace />} />
            <Route path="search" element={<SearchPage />} />
            <Route path="checkout" element={<CheckoutPage />} />
            <Route path="my-bookings" element={<MyBookingsPage />} />
            <Route path="group-lookup" element={<GroupBookingLookupPage />} />
            <Route path="hotels/:hotelId/room-types/:hotelRoomTypeId" element={<RoomDetailsPage />} />
            <Route path="privacy" element={<PrivacyPage />} />
            <Route element={<ProtectedRoute roles={['CUSTOMER']} />}>
              <Route path="personalization" element={<PersonalizationPage />} />
            </Route>
          </Route>

          <Route element={<ProtectedRoute roles={['CHAIN_ADMIN']} />}>
            <Route path="/ai/demo/occupancy" element={<OccupancyDemoPage />} />
          </Route>

          <Route element={<ProtectedRoute roles={['CHAIN_ADMIN']} />}>
            <Route path="/ai/demo/utility-anomalies" element={<UtilityDemoPage />} />
          </Route>

          {/* Internal Hotel Staff & Executive Admin Console (bắt buộc đăng nhập) */}
          <Route element={<ProtectedRoute roles={['CHAIN_ADMIN']} />}>
            <Route path="/ai/demo/group-room-assignment" element={<GroupDemoPage />} />
          </Route>

          <Route element={<ProtectedRoute />}>
            <Route element={<AdminLayout />}>
              {/* Dashboard chung cho toàn bộ nhân sự */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'DEPARTMENT_MANAGER', 'FINANCE', 'SALES_GROUP', 'RECEPTIONIST', 'HOUSEKEEPING', 'F_AND_B', 'MAINTENANCE']} />}>
          <Route path="/dashboard" element={<ManagementDashboard />} />
        </Route>

              {/* Dự báo tỷ lệ lấp đầy AI */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/ai/occupancy" element={<OccupancyPage />} />
              </Route>

              {/* Phân hệ Đặt phòng */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP', 'FINANCE']} />}>
                <Route path="/booking/list" element={<BookingListPage />} />
                <Route path="/admin/groups" element={<GroupManagementPage />} />
                <Route path="/booking/groups" element={<GroupManagementPage />} />
                <Route path="/booking/lookup" element={<MyBookingsPage />} />
                <Route path="/booking/group-lookup" element={<GroupBookingLookupPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST']} />}>
                <Route path="/booking/walk-in" element={<WalkInBookingPage />} />
                <Route path="/booking/rooming-list" element={<RoomingListImportPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="booking/policies" element={<PolicyManagementPage />} />
              </Route>

              {/* Phân hệ Vận hành & Nhà hàng */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'F_AND_B']} />}>
                <Route path="/operation/master-items" element={<MasterItemListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'F_AND_B', 'RECEPTIONIST']} />}>
                <Route path="/operation/menus" element={<MenuListPage />} />
                <Route path="/operation/room-service" element={<RoomServiceOrderPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'HOUSEKEEPING']} />}>
                <Route path="/operation/housekeeping" element={<HousekeepingPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'FINANCE']} />}>
                <Route path="/operation/night-audit" element={<NightAuditPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'PROPERTY_MANAGER']} />}>
                <Route path="/operation/schedulers" element={<SystemSchedulerListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/operation/media" element={<MediaManagementPage />} />
              </Route>

              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'ENGINEERING', 'REGION_MANAGER']} />}>

                <Route path="/operation/utility" element={<UtilityManagementPage />} />

              </Route>

              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST']} />}>

                <Route path="/operation/lodging-queue" element={<LodgingQueuePage />} />

              </Route>

              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER']} />}>

                <Route path="/finance/payroll-import" element={<PayrollImportPage />} />

              </Route>


              {/* Phân hệ Tài chính */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'FINANCE']} />}>
                <Route path="/finance/folios" element={<FolioPaymentPage />} />
              </Route>

              {/* Phân hệ Cơ cấu tổ chức */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER']} />}>
                <Route path="/organization/regions" element={<RegionListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/organization/hotels" element={<HotelListPage />} />
                <Route path="/organization/departments" element={<DepartmentListPage />} />
              </Route>

              {/* Phân hệ Định danh & Phân quyền (IAM) */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/identity/staffs" element={<StaffListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN']} />}>
                <Route path="/identity/roles" element={<RoleListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'SALES_GROUP']} />}>
                <Route path="/identity/guests" element={<GuestListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'SALES_GROUP']} />}>
                <Route path="/identity/companies" element={<CompanyListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'CHAIN_EXECUTIVE']} />}>
                <Route path="/identity/audit-logs" element={<AuditLogListPage />} />
              </Route>

              {/* Phân hệ Quản lý Tồn phòng */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/inventory/room-types" element={<RoomTypeListPage />} />
                <Route path="/inventory/hotel-room-types" element={<HotelRoomTypeListPage />} />
                <Route path="/inventory/hotel-room-types/:id" element={<HotelRoomTypeDetailPage />} />
                <Route path="/inventory/room-type-matrix" element={<HotelRoomTypeAllocationMatrixPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN']} />}>
                <Route path="/inventory/beds" element={<RoomBedListPage />} />
                <Route path="/inventory/features" element={<RoomFeatureListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER', 'RECEPTIONIST', 'HOUSEKEEPING', 'ENGINEERING']} />}>
                <Route path="/inventory/rooms" element={<RoomInstanceListPage />} />
              </Route>

              {/* Phân hệ Giá & Khuyến mại */}
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'REGION_MANAGER', 'PROPERTY_MANAGER']} />}>
                <Route path="/pricing/rules" element={<PricingRuleListPage />} />
                <Route path="/pricing/rule-types" element={<PricingRuleTypeListPage />} />
                <Route path="/pricing/campaigns" element={<CampaignListPage />} />
                <Route path="/pricing/discount-rules" element={<DiscountRuleListPage />} />
                <Route path="/pricing/discount-rule-types" element={<DiscountRuleTypeListPage />} />
                <Route path="/pricing/surcharge-rules" element={<SurchargeRuleListPage />} />
                <Route path="/pricing/age-policies" element={<HotelAgePolicyListPage />} />
                <Route path="/pricing/holiday-calendars" element={<HolidayCalendarListPage />} />
                <Route path="/pricing/vouchers" element={<VoucherListPage />} />
              </Route>
              <Route element={<ProtectedRoute roles={['CHAIN_ADMIN', 'FINANCE']} />}>
                <Route path="/pricing/tax-categories" element={<TaxCategoryListPage />} />
                <Route path="/pricing/vat-rules" element={<VatRuleListPage />} />
              </Route>

              {/* Fallback cho các module chưa triển khai */}
              <Route
                path="*"
                element={
                  <div className="flex flex-col items-center justify-center min-h-[50vh] text-center">
                    <h3 className="text-xl font-bold text-neutral-800">Mô-đun đang được phát triển</h3>
                    <p className="text-sm text-neutral-500 mt-1">
                      Tính năng này thuộc các giai đoạn tiếp theo trong lộ trình Modular Monolith.
                    </p>
                  </div>
                }
              />
            </Route>
          </Route>
        </Routes>
      </Suspense>
    </BrowserRouter>
  )
}

export default App
