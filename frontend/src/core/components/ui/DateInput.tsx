import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Calendar, ChevronLeft, ChevronRight, X } from 'lucide-react';
import { cn } from '../../utils/cn';

export interface DateInputProps {
  id?: string;
  label?: string;
  error?: string;
  value: string;
  onChange: (value: string) => void;
  min?: string;
  max?: string;
  disabled?: boolean;
  required?: boolean;
  placeholder?: string;
  className?: string;
  inputClassName?: string;
  clearable?: boolean;
}

const WEEKDAYS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];
const MONTHS = [
  'Tháng 1', 'Tháng 2', 'Tháng 3', 'Tháng 4',
  'Tháng 5', 'Tháng 6', 'Tháng 7', 'Tháng 8',
  'Tháng 9', 'Tháng 10', 'Tháng 11', 'Tháng 12',
];

function parseIsoDate(iso?: string): Date | null {
  if (!iso || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return null;
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
}

function toIsoDate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function formatDisplayDate(iso?: string): string {
  if (!iso || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return '';
  const [y, m, d] = iso.split('-');
  return `${d}/${m}/${y}`;
}

export const DateInput: React.FC<DateInputProps> = ({
  id,
  label,
  error,
  value,
  onChange,
  min,
  max,
  disabled = false,
  required = false,
  placeholder = 'dd/mm/yyyy',
  className,
  inputClassName,
  clearable = false,
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [openUpward, setOpenUpward] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  const selectedDate = useMemo(() => parseIsoDate(value), [value]);
  const todayIso = useMemo(() => toIsoDate(new Date()), []);

  const [viewDate, setViewDate] = useState<Date>(() => selectedDate || parseIsoDate(min) || new Date());

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setIsOpen(false);
    };
    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
      document.addEventListener('keydown', handleKeyDown);
    }
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen]);

  const handleToggle = () => {
    if (disabled) return;
    if (!isOpen) {
      const anchor = selectedDate || parseIsoDate(min) || new Date();
      setViewDate(new Date(anchor.getFullYear(), anchor.getMonth(), 1));
      if (containerRef.current) {
        const rect = containerRef.current.getBoundingClientRect();
        const spaceBelow = window.innerHeight - rect.bottom;
        setOpenUpward(spaceBelow < 330 && rect.top > 330);
      }
    }
    setIsOpen((prev) => !prev);
  };

  const year = viewDate.getFullYear();
  const month = viewDate.getMonth();

  const calendarDays = useMemo(() => {
    const firstDay = new Date(year, month, 1);
    const startOffset = (firstDay.getDay() + 6) % 7; // Monday = 0
    const daysInMonth = new Date(year, month + 1, 0).getDate();
    const cells: Array<{ iso: string; day: number; inMonth: boolean }> = [];

    const prevMonthLastDay = new Date(year, month, 0).getDate();
    for (let i = startOffset - 1; i >= 0; i--) {
      const d = new Date(year, month - 1, prevMonthLastDay - i);
      cells.push({ iso: toIsoDate(d), day: d.getDate(), inMonth: false });
    }
    for (let day = 1; day <= daysInMonth; day++) {
      const d = new Date(year, month, day);
      cells.push({ iso: toIsoDate(d), day, inMonth: true });
    }
    const remaining = 42 - cells.length;
    for (let i = 1; i <= remaining; i++) {
      const d = new Date(year, month + 1, i);
      cells.push({ iso: toIsoDate(d), day: d.getDate(), inMonth: false });
    }
    return cells;
  }, [year, month]);

  const isDisabledDay = (iso: string) => {
    if (min && iso < min) return true;
    if (max && iso > max) return true;
    return false;
  };

  return (
    <div ref={containerRef} className={cn('relative w-full', className)}>
      {label && (
        <label htmlFor={id} className="block text-xs font-bold text-neutral-700 mb-1">
          {label}
        </label>
      )}
      <button
        id={id}
        type="button"
        disabled={disabled}
        aria-required={required}
        onClick={handleToggle}
        className={cn(
          'w-full h-11 px-3.5 bg-white border border-neutral-300 rounded-xl text-sm flex items-center justify-between gap-2 text-left transition-all duration-150 cursor-pointer',
          'hover:border-neutral-400 focus:outline-none focus:ring-2 focus:ring-red-600 focus:border-red-600',
          'disabled:bg-neutral-100 disabled:text-neutral-400 disabled:cursor-not-allowed',
          error && 'border-red-600 focus:ring-red-600',
          inputClassName
        )}
      >
        <span className={cn('tabular-nums font-medium truncate', !value && 'text-neutral-400 font-normal')}>
          {value ? formatDisplayDate(value) : placeholder}
        </span>
        <span className="flex items-center gap-1 shrink-0">
          {clearable && value && !disabled && (
            <span
              role="button"
              tabIndex={0}
              aria-label="Xóa ngày"
              onClick={(e) => {
                e.stopPropagation();
                onChange('');
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.stopPropagation();
                  onChange('');
                }
              }}
              className="p-0.5 rounded-md text-neutral-400 hover:text-red-600 hover:bg-red-50"
            >
              <X className="w-3.5 h-3.5" />
            </span>
          )}
          <Calendar className="w-4 h-4 text-neutral-500" />
        </span>
      </button>

      {isOpen && (
        <div
          className={cn(
            'absolute left-0 z-50 w-72 bg-white border border-neutral-200 rounded-2xl shadow-xl p-3.5 select-none',
            openUpward ? 'bottom-full mb-1.5' : 'top-full mt-1.5'
          )}
        >
          {/* Header */}
          <div className="flex items-center justify-between mb-2.5">
            <button
              type="button"
              aria-label="Tháng trước"
              onClick={() => setViewDate(new Date(year, month - 1, 1))}
              className="p-1.5 rounded-lg text-neutral-600 hover:bg-neutral-100 hover:text-neutral-900 cursor-pointer"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="text-sm font-extrabold text-neutral-900">
              {MONTHS[month]} {year}
            </span>
            <button
              type="button"
              aria-label="Tháng sau"
              onClick={() => setViewDate(new Date(year, month + 1, 1))}
              className="p-1.5 rounded-lg text-neutral-600 hover:bg-neutral-100 hover:text-neutral-900 cursor-pointer"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          {/* Weekday Headers */}
          <div className="grid grid-cols-7 gap-1 mb-1">
            {WEEKDAYS.map((wd) => (
              <div key={wd} className="text-center text-[11px] font-bold text-neutral-400 py-1">
                {wd}
              </div>
            ))}
          </div>

          {/* Days Grid */}
          <div className="grid grid-cols-7 gap-1">
            {calendarDays.map((cell) => {
              const isSelected = cell.iso === value;
              const isToday = cell.iso === todayIso;
              const dayDisabled = isDisabledDay(cell.iso);

              return (
                <button
                  key={cell.iso}
                  type="button"
                  disabled={dayDisabled}
                  onClick={() => {
                    onChange(cell.iso);
                    setIsOpen(false);
                  }}
                  className={cn(
                    'h-8 w-full rounded-lg text-xs font-semibold tabular-nums transition-colors flex items-center justify-center',
                    dayDisabled
                      ? 'text-neutral-300 cursor-not-allowed'
                      : 'cursor-pointer hover:bg-red-50 hover:text-red-600',
                    !cell.inMonth && !isSelected && !dayDisabled && 'text-neutral-400',
                    cell.inMonth && !isSelected && !dayDisabled && 'text-neutral-800',
                    isToday && !isSelected && 'ring-1 ring-red-400 text-red-600 font-bold',
                    isSelected && 'bg-red-600 text-white hover:bg-red-700 hover:text-white font-bold shadow-sm'
                  )}
                >
                  {cell.day}
                </button>
              );
            })}
          </div>

          {/* Footer */}
          <div className="flex items-center justify-between pt-2.5 mt-2 border-t border-neutral-100 text-xs">
            {clearable ? (
              <button
                type="button"
                onClick={() => {
                  onChange('');
                  setIsOpen(false);
                }}
                className="font-semibold text-neutral-500 hover:text-neutral-800 px-2 py-1 rounded-lg hover:bg-neutral-100 cursor-pointer"
              >
                Xóa
              </button>
            ) : (
              <span />
            )}
            <button
              type="button"
              disabled={isDisabledDay(todayIso)}
              onClick={() => {
                onChange(todayIso);
                setIsOpen(false);
              }}
              className="font-bold text-red-600 hover:text-red-700 disabled:text-neutral-300 px-2 py-1 rounded-lg hover:bg-red-50 cursor-pointer"
            >
              Hôm nay
            </button>
          </div>
        </div>
      )}

      {error && <p className="text-xs font-medium text-red-600 mt-1">{error}</p>}
    </div>
  );
};

export default DateInput;
