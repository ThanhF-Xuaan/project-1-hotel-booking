import React from 'react'
import { Link } from 'react-router-dom'
import { ShieldCheck, Info, ExternalLink } from 'lucide-react'
import sectionBg from '../../../assets/section.png'

export const PublicFooter: React.FC = () => {
  return (
    <footer className="bg-neutral-50 text-neutral-700 pb-10 border-t border-neutral-200">
      {/* Top Editorial Wordmark Banner (Full-bleed w-full with section.jpg) */}
      <div className="relative w-full overflow-hidden py-24 sm:py-26">
        <img
          src={sectionBg}
          alt=""
          aria-hidden="true"
          className="absolute inset-0 w-full h-full object-cover object-center"
        />
        <div className="absolute inset-0 bg-black/35" />
        <div className="relative z-10 max-w-7xl mx-auto px-4 md:px-6 flex flex-col items-center text-center space-y-2.5">
          <div className="inline-flex items-center gap-2.5">
            <span className="font-serif text-lg sm:text-xl font-medium tracking-[0.22em] uppercase text-white drop-shadow-xs">
              HOTEL GRAND • SMARTSTAY
            </span>
          </div>
          <p className="text-[11px] uppercase tracking-[0.26em] text-white/85">
            Hospitality &amp; Intelligent Reservation Portal
          </p>
        </div>
      </div>

      <div className="max-w-7xl mx-auto px-4 md:px-6 pt-10 space-y-10">

        {/* Middle Navigation & Info Grid */}
        <div className="grid grid-cols-1 md:grid-cols-12 gap-8 py-10 border-y border-neutral-200">
          <div className="md:col-span-6 space-y-4">
            <h3 className="font-serif text-base font-medium text-neutral-900">
              Nền tảng Quản trị &amp; Đặt phòng Khách sạn Thông minh
            </h3>
            <p className="text-xs sm:text-sm text-neutral-600 leading-relaxed max-w-lg">
              Tích hợp Trợ lý Trí tuệ nhân tạo (AI Advisor), định giá thời gian thực và quy trình lưu trú chuẩn chuỗi. Kiến trúc phân tầng Modular Monolith trên nền Java 21, Spring Boot và React Vite.
            </p>
            <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-xl bg-white border border-neutral-200 text-xs text-neutral-700">
              <ShieldCheck className="w-4 h-4 text-emerald-600 shrink-0" />
              <span>Bảo vệ quyền dữ liệu theo Luật 91/2025/QH15 &amp; NĐ 356/2025/NĐ-CP</span>
            </div>
          </div>

          <div className="md:col-span-3">
            <h4 className="text-[11px] font-bold uppercase tracking-[0.2em] text-red-600 mb-4">
              Cổng Dịch Vụ
            </h4>
            <ul className="space-y-2.5 text-xs sm:text-sm">
              <li>
                <Link to="/portal/search" className="text-neutral-700 hover:text-red-600 transition-colors">
                  Tìm kiếm &amp; Đặt phòng
                </Link>
              </li>
              <li>
                <Link to="/portal/my-bookings" className="text-neutral-700 hover:text-red-600 transition-colors">
                  Tra cứu Đặt phòng của tôi
                </Link>
              </li>
              <li>
                <Link to="/portal/group-lookup" className="text-neutral-700 hover:text-red-600 transition-colors">
                  Tra cứu Hợp đồng đoàn
                </Link>
              </li>
              <li>
                <Link to="/login" className="text-neutral-700 hover:text-red-600 transition-colors inline-flex items-center gap-1">
                  Cổng Quản trị Nội bộ
                  <ExternalLink className="w-3 h-3 text-neutral-400" />
                </Link>
              </li>
            </ul>
          </div>

          <div className="md:col-span-3">
            <h4 className="text-[11px] font-bold uppercase tracking-[0.2em] text-red-600 mb-4">
              Pháp Lý &amp; Học Thuật
            </h4>
            <ul className="space-y-2.5 text-xs sm:text-sm">
              <li>
                <Link to="/portal/privacy" className="text-neutral-700 hover:text-red-600 transition-colors">
                  Chính sách Dữ liệu Cá nhân
                </Link>
              </li>
              <li>
                <a
                  href="https://utc.edu.vn"
                  target="_blank"
                  rel="noreferrer"
                  className="text-neutral-700 hover:text-red-600 transition-colors inline-flex items-center gap-1"
                >
                  Trường Đại học GTVT (UTC)
                  <ExternalLink className="w-3 h-3 text-neutral-400" />
                </a>
              </li>
              <li className="text-neutral-500">
                Khoa Công nghệ Thông tin
              </li>
            </ul>
          </div>
        </div>

        {/* Academic Demo & Data Safety Notice */}
        <div className="rounded-2xl bg-white border border-neutral-200 p-5 md:p-6 shadow-2xs">
          <div className="flex items-start gap-3.5">
            <div className="p-2 rounded-xl bg-red-50 text-red-600 border border-red-100 shrink-0 mt-0.5">
              <Info className="w-4 h-4" />
            </div>
            <div className="space-y-1.5 text-xs leading-relaxed">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-bold text-neutral-900 text-xs sm:text-sm">
                  Thông báo Dự án Nghiên cứu &amp; Trình diễn Đồ án (Đại học Giao thông vận tải - UTC)
                </span>
                <span className="px-2.5 py-0.5 rounded-full bg-amber-50 text-amber-800 text-[11px] font-semibold border border-amber-200">
                  Môi trường Demo Thử nghiệm
                </span>
              </div>
              <p className="text-neutral-600">
                Hệ thống <strong>SmartStay</strong> được xây dựng phục vụ mục đích nghiên cứu học thuật và trình diễn đồ án môn học / đồ án tốt nghiệp tại Trường Đại học GTVT (UTC). Toàn bộ danh mục phòng nghỉ, biểu phí và giao dịch thanh toán trực tuyến đang sử dụng môi trường giả lập (VNPAY Sandbox), hoàn toàn không phát sinh giao dịch tài chính thật.
              </p>
              <p className="text-amber-800 text-[12px] font-medium">
                Cảnh báo an toàn dữ liệu: Người dùng vui lòng <strong>không cung cấp giấy tờ tùy thân (CCCD/Hộ chiếu) thật hoặc thông tin định danh nhạy cảm</strong> khi trải nghiệm phiên bản demo công khai.
              </p>
            </div>
          </div>
        </div>

        {/* Bottom Copyright */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-3 text-xs text-neutral-500">
          <p>© 2026 SmartStay System • Đại học Giao thông vận tải (UTC) • All rights reserved.</p>
          <p className="text-[11px] text-neutral-500">
            Hạ tầng OCI Cloud • Nginx Gateway • Keycloak IAM Security
          </p>
        </div>
      </div>
    </footer>
  )
}

export default PublicFooter

