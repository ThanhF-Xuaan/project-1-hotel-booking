import React, { useEffect } from 'react';
import { createPortal } from 'react-dom';
import { CheckCircle2, AlertCircle, X } from 'lucide-react';
import { cn } from '../../utils/cn';

export interface ToastMessage {
  id: number;
  type: 'success' | 'error';
  title?: string;
  message: string;
}

export interface ToastContainerProps {
  toasts: ToastMessage[];
  onDismiss: (id: number) => void;
}

export const ToastContainer: React.FC<ToastContainerProps> = ({ toasts, onDismiss }) => {
  useEffect(() => {
    if (toasts.length === 0) return;
    const timers = toasts.map((t) => setTimeout(() => onDismiss(t.id), 5000));
    return () => {
      timers.forEach(clearTimeout);
    };
  }, [toasts, onDismiss]);

  if (toasts.length === 0) return null;

  return createPortal(
    <div
      aria-live="polite"
      className="fixed top-5 right-5 z-[11000] flex flex-col gap-2.5 max-w-md w-[calc(100vw-2.5rem)] pointer-events-none"
    >
      {toasts.map((t) => {
        const isSuccess = t.type === 'success';
        return (
          <div
            key={t.id}
            role="status"
            className={cn(
              'pointer-events-auto flex items-start gap-3 p-4 rounded-2xl border shadow-xl bg-white transition-all duration-200 animate-in fade-in slide-in-from-top-2',
              isSuccess ? 'border-emerald-200' : 'border-red-200'
            )}
          >
            <div
              className={cn(
                'w-8 h-8 rounded-xl flex items-center justify-center shrink-0',
                isSuccess ? 'bg-emerald-100 text-emerald-600' : 'bg-red-100 text-red-600'
              )}
            >
              {isSuccess ? <CheckCircle2 className="w-5 h-5" /> : <AlertCircle className="w-5 h-5" />}
            </div>
            <div className="flex-1 min-w-0">
              {t.title && (
                <p className="text-xs font-extrabold text-neutral-900 mb-0.5">{t.title}</p>
              )}
              <p className="text-xs font-medium text-neutral-700 leading-relaxed">{t.message}</p>
            </div>
            <button
              type="button"
              aria-label="Đóng thông báo"
              onClick={() => onDismiss(t.id)}
              className="p-1 rounded-lg text-neutral-400 hover:text-neutral-700 hover:bg-neutral-100 cursor-pointer shrink-0"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        );
      })}
    </div>,
    document.body
  );
};

export default ToastContainer;
