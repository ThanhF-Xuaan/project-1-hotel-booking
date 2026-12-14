import React from 'react';
import { MapPin, Phone, Star, ArrowRight, Sparkles, Building2 } from 'lucide-react';
import Button from '../../../core/components/ui/Button';
import type { AvailableHotelDto } from '../types/portal.types';
import { formatCurrency } from '../../../core/utils/currency';

interface HotelCardItemProps {
  hotel: AvailableHotelDto;
  onSelectHotel: (hotel: AvailableHotelDto) => void;
}

export const HotelCardItem: React.FC<HotelCardItemProps> = ({ hotel, onSelectHotel }) => {
  const fallbackCover =
    hotel.hotelId === 2
      ? 'https://images.unsplash.com/photo-1571003123894-1f0594d2b5d9?auto=format&fit=crop&w=1200&q=80'
      : hotel.hotelId === 3
      ? 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1200&q=80'
      : 'https://images.unsplash.com/photo-1542314831-068cd1dbfeeb?auto=format&fit=crop&w=1200&q=80';

  const imageUrl = hotel.coverImageUrl || fallbackCover;

  return (
    <article
      className={`portal-card-enter bg-white rounded-2xl border transition-all overflow-hidden flex flex-col md:flex-row md:min-h-[256px] group ${
        hotel.isTarget
          ? 'border-red-300 ring-2 ring-red-600/15 shadow-sm'
          : 'border-neutral-200 hover:border-neutral-300 shadow-2xs hover:shadow-md'
      }`}
    >
      {/* Cover Image Container (fixed height so intrinsic image ratio never stretches card) */}
      <div className="relative w-full h-52 md:w-80 lg:w-[340px] md:h-64 shrink-0 overflow-hidden bg-neutral-100">
        <img
          src={imageUrl}
          alt={hotel.hotelName}
          className="absolute inset-0 w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
          loading="lazy"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-black/45 via-transparent to-black/20 pointer-events-none" />
        <div className="absolute top-3.5 left-3.5 right-3.5 flex flex-wrap gap-1.5">
          {hotel.isTarget && (
            <span className="px-2.5 py-1 bg-red-600 text-white text-[11px] font-bold rounded-lg flex items-center gap-1 shadow-sm">
              <Star className="w-3 h-3 fill-white text-white" />
              Khách sạn bạn đã chọn
            </span>
          )}
          <span className="px-2.5 py-1 bg-white/95 backdrop-blur-xs text-neutral-900 text-[11px] font-semibold rounded-lg flex items-center gap-1 shadow-2xs">
            <Building2 className="w-3 h-3 text-red-600" />
            {hotel.regionName || 'Khách sạn'}
          </span>
        </div>
      </div>

      {/* Hotel Info & Pricing Details */}
      <div className="p-5 sm:p-6 flex-1 min-w-0 flex flex-col justify-between gap-4">
        <div className="space-y-2.5">
          {/* Rating & Availability Eyebrow */}
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <div className="flex text-amber-400">
                {[...Array(5)].map((_, i) => (
                  <Star key={i} className="w-3.5 h-3.5 fill-amber-400" />
                ))}
              </div>
              <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-neutral-500">
                5 Sao Quốc Tế
              </span>
            </div>
            {hotel.availableRoomTypesCount > 0 && (
              <span className="text-[11px] font-semibold text-neutral-600 bg-neutral-100 px-2.5 py-0.5 rounded-full">
                {hotel.availableRoomTypesCount} hạng phòng khả dụng
              </span>
            )}
          </div>

          {/* Title */}
          <h3 className="font-serif text-xl sm:text-2xl font-normal text-neutral-900 group-hover:text-red-600 transition-colors leading-snug">
            {hotel.hotelName}
          </h3>

          {/* Address & Phone */}
          <div className="space-y-1 text-xs text-neutral-600">
            <p className="flex items-start gap-1.5">
              <MapPin className="w-3.5 h-3.5 text-red-600 shrink-0 mt-0.5" />
              <span className="line-clamp-2">{hotel.address}</span>
            </p>
            {hotel.phone && (
              <p className="flex items-center gap-1.5 text-neutral-500">
                <Phone className="w-3.5 h-3.5 text-neutral-400 shrink-0" />
                <span>{hotel.phone}</span>
              </p>
            )}
          </div>

          {/* Voucher Badge (if applied) */}
          {hotel.appliedVoucherCode && (
            <div className="inline-flex items-center gap-1.5 px-2.5 py-1 bg-emerald-50 text-emerald-700 border border-emerald-200 rounded-lg text-xs font-semibold">
              <Sparkles className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
              <span>
                Đã áp dụng mã: <strong>{hotel.appliedVoucherCode}</strong>
                {hotel.voucherDiscountAmount && hotel.voucherDiscountAmount > 0
                  ? ` (Giảm -${formatCurrency(hotel.voucherDiscountAmount)}/đêm)`
                  : ''}
              </span>
            </div>
          )}
        </div>

        {/* Pricing & CTA */}
        <div className="pt-4 border-t border-neutral-100 flex flex-col sm:flex-row sm:items-end justify-between gap-3">
          <div>
            <span className="text-[11px] uppercase tracking-wider text-neutral-500 font-medium block">
              Giá phòng từ
            </span>
            <div className="flex items-baseline gap-1 mt-0.5">
              <span className="text-xl sm:text-2xl font-extrabold text-red-600 tracking-tight">
                {formatCurrency(hotel.minPricePerNight || 0)}
              </span>
              <span className="text-xs text-neutral-500 font-medium">/ đêm</span>
            </div>
          </div>

          <Button
            onClick={() => onSelectHotel(hotel)}
            className="flex items-center justify-center gap-2 bg-red-600 hover:bg-red-700 text-white font-bold h-11 px-5 rounded-xl shadow-xs cursor-pointer shrink-0"
          >
            <span>Xem phòng trống &amp; Đặt ngay</span>
            <ArrowRight className="w-4 h-4" />
          </Button>
        </div>
      </div>
    </article>
  );
};

export default HotelCardItem;

