import { HotelKnowledgePanel } from './HotelKnowledgePanel';
import React, { useState, useEffect, useRef } from 'react';
import {
  Sparkles,
  Bot,
  X,
  Send,
  RotateCcw,
  AlertTriangle,
  Info,
  Clock,
} from 'lucide-react';
import {
  sendAdvisorChat,
  sendAdvisorRefresh,
  sendUnifiedChat,
} from '../../services/roomAdvisorService';
import { RoomRecommendationCard } from './RoomRecommendationCard';
import { KnowledgeAnswerBlock } from './KnowledgeAnswerBlock';
import { RoomComparisonBlock } from './RoomComparisonBlock';
import type {
  AdvisorResultDto,
  AdvisorRecommendation,
  AdvisorSearchCriteria,
  ChatMessage,
  AdvisorClientError,
  KnowledgeAnswer,
  RoomComparisonMatrix,
  UnifiedAdvisorResult,
} from '../../types/roomAdvisor.types';

interface RoomAdvisorWidgetProps {
  onViewRoomDetails?: (recommendation: AdvisorRecommendation, criteria: AdvisorSearchCriteria) => void;
  isOpenExternal?: boolean;
  onCloseExternal?: () => void;
  onOpenExternal?: () => void;
  onOpenGroupInquiry?: () => void;
}

const REQUIRED_SEARCH_FIELDS = ['Địa điểm', 'Ngày nhận & trả', 'Số khách', 'Ngân sách'];

function dateFromToday(days: number): string {
  const date = new Date();
  date.setDate(date.getDate() + days);
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function createStarterPrompt(): string {
  return `Tìm phòng ở Hạ Long từ ${dateFromToday(2)} đến ${dateFromToday(4)} cho 2 người lớn, `
    + 'ngân sách tối đa 7.000.000 VND cả kỳ theo báo giá hệ thống';
}

let messageIdCounter = 0;
function createMessageId(prefix: string): string {
  messageIdCounter += 1;
  return `${prefix}-${Date.now()}-${messageIdCounter}`;
}

const ADVISOR_STORAGE_KEY = 't12_advisor_chat_session';
export const ADVISOR_AUTO_REOPEN_KEY = 't12_advisor_auto_reopen';
const SESSION_MAX_AGE_MS = 30 * 60 * 1000; // 30 phút

interface StoredAdvisorSession {
  sessionId?: string;
  sessionVersion?: number;
  messages: Array<{
    id: string;
    sender: 'user' | 'assistant' | 'system';
    text: string;
    timestamp: string;
    result?: AdvisorResultDto;
    knowledge?: KnowledgeAnswer;
    comparison?: RoomComparisonMatrix;
    intent?: UnifiedAdvisorResult['intent'];
    isError?: boolean;
    rateLimitCountdown?: number;
  }>;
  lastUpdated: number;
}

const loadSavedSession = (): {
  savedMessages: ChatMessage[];
  savedSessionId?: string;
  savedVersion?: number;
} => {
  try {
    const raw = sessionStorage.getItem(ADVISOR_STORAGE_KEY);
    if (!raw) return { savedMessages: [INITIAL_MESSAGE] };
    const parsed: StoredAdvisorSession = JSON.parse(raw);
    if (Date.now() - parsed.lastUpdated > SESSION_MAX_AGE_MS) {
      sessionStorage.removeItem(ADVISOR_STORAGE_KEY);
      return { savedMessages: [INITIAL_MESSAGE] };
    }
    const hydratedMessages: ChatMessage[] = (parsed.messages || []).map((m) => ({
      ...m,
      timestamp: new Date(m.timestamp),
    }));
    return {
      savedMessages: hydratedMessages.length > 0 ? hydratedMessages : [INITIAL_MESSAGE],
      savedSessionId: parsed.sessionId,
      savedVersion: parsed.sessionVersion,
    };
  } catch {
    return { savedMessages: [INITIAL_MESSAGE] };
  }
};

const INITIAL_MESSAGE: ChatMessage = {
  id: 'welcome-msg',
  sender: 'assistant',
  text: 'Xin chào quý khách! Tôi là Trợ lý AI Hotel Grand. Hãy cho tôi biết nhu cầu đặt phòng của quý khách (địa điểm, ngày đi, ngày về, số người, ngân sách hoặc tiện ích mong muốn), tôi sẽ tìm những phòng phù hợp nhất!',
  timestamp: new Date(1700000000000),
};

export const RoomAdvisorWidget: React.FC<RoomAdvisorWidgetProps> = ({
  onViewRoomDetails,
  isOpenExternal,
  onCloseExternal,
  onOpenExternal,
  onOpenGroupInquiry,
}) => {
  const [isUnified] = useState(() => {
    if (import.meta.env.VITE_ADVISOR_UNIFIED === 'false') return false;
    if (typeof window !== 'undefined') {
      if ((window as Window & { __VITE_ADVISOR_UNIFIED?: boolean }).__VITE_ADVISOR_UNIFIED === false) return false;
      try {
        const saved = sessionStorage.getItem('VITE_ADVISOR_UNIFIED');
        if (saved === 'false') return false;
        if (saved === 'true') return true;
      } catch {
        // ignore storage errors
      }
    }
    return true;
  });
  const [mode, setMode] = useState<'rooms' | 'knowledge'>('rooms');
  const [internalIsOpen, setInternalIsOpen] = useState(false);
  const isOpen = typeof isOpenExternal === 'boolean' ? isOpenExternal : internalIsOpen;

  const [inputMessage, setInputMessage] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [initialData] = useState(loadSavedSession);
  const [sessionId, setSessionId] = useState<string | undefined>(initialData.savedSessionId);
  const [sessionVersion, setSessionVersion] = useState<number | undefined>(initialData.savedVersion);
  const [cooldownSeconds, setCooldownSeconds] = useState<number>(0);

  const [messages, setMessages] = useState<ChatMessage[]>(initialData.savedMessages);
  const [starterPrompt] = useState(createStarterPrompt);

  const messagesEndRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const requestGeneration = useRef(0);
  const activeRequest = useRef<AbortController | null>(null);

  useEffect(() => () => {
    requestGeneration.current += 1;
    activeRequest.current?.abort();
    activeRequest.current = null;
  }, []);

  const beginRequest = () => {
    const controller = new AbortController();
    const generation = ++requestGeneration.current;
    activeRequest.current = controller;
    return { controller, isCurrent: () => generation === requestGeneration.current && !controller.signal.aborted };
  };

  const handleOpen = () => {
    setInternalIsOpen(true);
    onOpenExternal?.();
  };

  const handleUseStarterPrompt = () => {
    setInputMessage(starterPrompt);
    requestAnimationFrame(() => inputRef.current?.focus());
  };

  const showStarterPrompt = !isLoading && !messages.some((message) => message.sender === 'user');
  const lastUserMessageText = [...messages].reverse().find((message) => message.sender === 'user')?.text;

  const handleClose = () => {
    setInternalIsOpen(false);
    onCloseExternal?.();
  };

  // Auto scroll to bottom of chat
  useEffect(() => {
    if (isOpen) {
      messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
      inputRef.current?.focus();
    }
  }, [messages, isOpen, isLoading]);

  // Rate-limiting cooldown countdown timer
  useEffect(() => {
    if (cooldownSeconds <= 0) return;

    const timer = setInterval(() => {
      setCooldownSeconds((prev) => {
        if (prev <= 1) {
          clearInterval(timer);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);

    return () => clearInterval(timer);
  }, [cooldownSeconds]);

  // Tự động lưu hội thoại vào sessionStorage (chỉ lưu khi có tin nhắn thực tế của người dùng)
  useEffect(() => {
    const hasUserMessage = messages.some((m) => m.sender === 'user');
    if (!hasUserMessage && !sessionId) return;
    try {
      const payload: StoredAdvisorSession = {
        sessionId,
        sessionVersion,
        messages: messages.map((m) => ({
          ...m,
          timestamp: m.timestamp instanceof Date ? m.timestamp.toISOString() : String(m.timestamp),
        })),
        lastUpdated: Date.now(),
      };
      sessionStorage.setItem(ADVISOR_STORAGE_KEY, JSON.stringify(payload));
    } catch (err) {
      console.warn('Không thể lưu session chat vào sessionStorage:', err);
    }
  }, [messages, sessionId, sessionVersion]);

  const handleSendMessage = async (
    textToSend?: string,
    policyHotelId?: number,
    compareRoomTypeIds?: number[]
  ) => {
    const text = (textToSend || inputMessage).trim();
    if (!text || activeRequest.current || isLoading || cooldownSeconds > 0) return;
    const request = beginRequest();

    const userMessage: ChatMessage = {
      id: createMessageId('user'),
      sender: 'user',
      text,
      timestamp: new Date(),
    };

    setMessages((prev) => [...prev, userMessage]);
    setInputMessage('');
    setIsLoading(true);

    try {
      if (isUnified) {
        const unifiedResult = await sendUnifiedChat({
          message: text,
          sessionId,
          expectedSessionVersion: sessionVersion,
          policyHotelId,
          ...(compareRoomTypeIds && compareRoomTypeIds.length > 0 ? { compareRoomTypeIds } : {}),
        }, { signal: request.controller.signal });
        if (!request.isCurrent()) return;

        const nextSessionId = unifiedResult.sessionId ?? unifiedResult.advisor?.sessionId;
        const nextVersion = unifiedResult.sessionVersion ?? unifiedResult.advisor?.sessionVersion;
        if (nextSessionId) setSessionId(nextSessionId);
        if (typeof nextVersion === 'number') setSessionVersion(nextVersion);

        let replyText: string;
        if (unifiedResult.comparison?.status === 'READY' && unifiedResult.intent === 'ROOM_COMPARISON') {
          replyText = 'Tôi đã tổng hợp bảng đối chiếu chi tiết và phân tích đánh đổi giữa các hạng phòng phù hợp nhất:';
        } else if (unifiedResult.intent === 'ROOM_COMPARISON' && unifiedResult.comparison?.tradeOffSummary) {
          replyText = unifiedResult.comparison.tradeOffSummary;
        } else {
          replyText = unifiedResult.advisor?.reply
            || (unifiedResult.knowledge ? '' : 'Dưới đây là thông tin tôi tìm được cho bạn:');
        }

        const botMessage: ChatMessage = {
          id: createMessageId('bot'),
          sender: 'assistant',
          text: replyText,
          timestamp: new Date(),
          result: unifiedResult.advisor,
          knowledge: unifiedResult.knowledge,
          comparison: unifiedResult.comparison,
          intent: unifiedResult.intent,
        };

        setMessages((prev) => [...prev, botMessage]);
      } else {
        const result: AdvisorResultDto = await sendAdvisorChat({
          contractVersion: '2.0',
          message: text,
          sessionId,
          expectedSessionVersion: sessionVersion,
        }, { signal: request.controller.signal });
        if (!request.isCurrent()) return;

        if (result.sessionId) {
          setSessionId(result.sessionId);
        }
        if (typeof result.sessionVersion === 'number') {
          setSessionVersion(result.sessionVersion);
        }

        const botMessage: ChatMessage = {
          id: createMessageId('bot'),
          sender: 'assistant',
          text: result.reply,
          timestamp: new Date(),
          result,
        };

        setMessages((prev) => [...prev, botMessage]);
      }
    } catch (err: unknown) {
      if (!request.isCurrent()) return;
      const clientErr = err as AdvisorClientError;

      if (clientErr.isRateLimited && clientErr.retryAfterSeconds) {
        setCooldownSeconds(clientErr.retryAfterSeconds);
      }

      const errorMessage: ChatMessage = {
        id: createMessageId('err'),
        sender: 'system',
        text: clientErr.message || 'Hệ thống đang bận. Vui lòng thử lại sau giây lát.',
        timestamp: new Date(),
        isError: true,
        rateLimitCountdown: clientErr.retryAfterSeconds,
      };

      setMessages((prev) => [...prev, errorMessage]);

      if (clientErr.isSessionExpired) {
        sessionStorage.removeItem(ADVISOR_STORAGE_KEY);
        sessionStorage.removeItem(ADVISOR_AUTO_REOPEN_KEY);
        setSessionId(undefined);
        setSessionVersion(undefined);
      }

      if (clientErr.isSessionConflict && sessionId) {
        try {
          const resynced = await sendAdvisorRefresh({
            contractVersion: '2.0',
            sessionId,
          }, { signal: request.controller.signal });
          if (!request.isCurrent()) return;
          if (typeof resynced.sessionVersion === 'number') {
            setSessionVersion(resynced.sessionVersion);
          }
          setMessages((prev) => [
            ...prev,
            {
              id: createMessageId('resync'),
              sender: 'system',
              text: 'Đã tự động đồng bộ lại phiên tư vấn. Vui lòng gửi lại yêu cầu của bạn.',
              timestamp: new Date(),
            },
          ]);
        } catch {
          if (!request.isCurrent()) return;
          setSessionId(undefined);
          setSessionVersion(undefined);
        }
      }
    } finally {
      if (request.isCurrent()) {
        activeRequest.current = null;
        setIsLoading(false);
      }
    }
  };

  const handleResetSession = () => {
    sessionStorage.removeItem(ADVISOR_STORAGE_KEY);
    sessionStorage.removeItem(ADVISOR_AUTO_REOPEN_KEY);
    requestGeneration.current += 1;
    activeRequest.current?.abort();
    activeRequest.current = null;
    setIsLoading(false);
    setInputMessage('');
    setSessionId(undefined);
    setSessionVersion(undefined);
    setCooldownSeconds(0);
    setMessages([
      INITIAL_MESSAGE,
      {
        id: createMessageId('sys-reset'),
        sender: 'system',
        text: 'Phiên tư vấn đã được làm mới. Quý khách có thể bắt đầu yêu cầu mới.',
        timestamp: new Date(),
      },
    ]);
  };

  const handleRefreshRecommendations = async () => {
    if (!sessionId || activeRequest.current || isLoading || cooldownSeconds > 0) return;
    const request = beginRequest();

    setIsLoading(true);
    try {
      const result = await sendAdvisorRefresh({
        contractVersion: '2.0',
        sessionId,
        expectedSessionVersion: sessionVersion,
      }, { signal: request.controller.signal });
      if (!request.isCurrent()) return;

      if (typeof result.sessionVersion === 'number') {
        setSessionVersion(result.sessionVersion);
      }

      const botMessage: ChatMessage = {
        id: createMessageId('refresh'),
        sender: 'assistant',
        text: result.reply || 'Đã làm mới thông tin giá và phòng trống.',
        timestamp: new Date(),
        result,
      };

      setMessages((prev) => [...prev, botMessage]);
    } catch (err: unknown) {
      if (!request.isCurrent()) return;
      const clientErr = err as AdvisorClientError;
      if (clientErr.isRateLimited && clientErr.retryAfterSeconds) {
        setCooldownSeconds(clientErr.retryAfterSeconds);
      }
      setMessages((prev) => [
        ...prev,
        {
          id: createMessageId('refresh-err'),
          sender: 'system',
          text: clientErr.message || 'Không thể làm mới kết quả.',
          timestamp: new Date(),
          isError: true,
        },
      ]);
    } finally {
      if (request.isCurrent()) {
        activeRequest.current = null;
        setIsLoading(false);
      }
    }
  };

  return (
    <>
      {/* Floating Launcher Button */}
      {!isOpen && (
        <button
          onClick={handleOpen}
          aria-label="Mở Trợ lý Tìm phòng AI"
          className="group fixed bottom-5 right-5 z-50 flex items-center gap-2 bg-neutral-900/95 hover:bg-red-600 text-white border border-white/15 backdrop-blur-md px-4 py-2.5 rounded-full shadow-xl hover:shadow-2xl transition-all duration-200 hover:-translate-y-0.5 focus:outline-none focus:ring-2 focus:ring-red-600 cursor-pointer"
        >
          <Sparkles className="w-4 h-4 text-red-500 group-hover:text-white transition-colors" />
          <span className="text-xs sm:text-sm font-semibold tracking-wide whitespace-nowrap">Hỏi trợ lý</span>
        </button>
      )}

      {/* Floating Chat Drawer / Window */}
      {isOpen && (
        <div
          role="dialog"
          aria-labelledby="advisor-dialog-title"
          className="fixed bottom-4 right-4 sm:bottom-6 sm:right-6 z-50 w-[calc(100vw-2rem)] sm:w-[480px] md:w-[540px] max-h-[85vh] h-[720px] bg-white rounded-2xl shadow-2xl border border-neutral-200 flex flex-col overflow-hidden animate-in fade-in slide-in-from-bottom-5 duration-200"
        >
          {/* Header */}
          <div className="bg-neutral-900 text-white px-4 py-3.5 flex items-center justify-between border-b border-neutral-800">
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-full bg-[#EE0000] flex items-center justify-center text-white shadow-sm">
                <Bot className="w-5 h-5" />
              </div>
              <div>
                <div className="flex items-center gap-2">
                  <h2 id="advisor-dialog-title" className="font-semibold text-sm sm:text-base text-white">
                    Trợ lý AI Tìm phòng
                  </h2>
                  <span className="text-[10px] bg-red-950 text-red-300 border border-red-800 px-1.5 py-0.5 rounded font-mono font-medium">
                    T12 R1
                  </span>
                </div>
                <p className="text-xs text-neutral-400">
                  {isUnified ? 'Tìm phòng và tra cứu chính sách' : 'Tư vấn thông minh & giá trực tiếp'}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-1">
              {sessionId && (
                <button
                  onClick={handleResetSession}
                  title="Làm mới phiên hội thoại"
                  aria-label="Làm mới phiên"
                  className="p-1.5 text-neutral-400 hover:text-white hover:bg-neutral-800 rounded-lg transition-colors"
                >
                  <RotateCcw className="w-4 h-4" />
                </button>
              )}
              <button
                onClick={handleClose}
                aria-label="Đóng Trợ lý"
                className="p-1.5 text-neutral-400 hover:text-white hover:bg-neutral-800 rounded-lg transition-colors"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
          </div>

          {!isUnified && (
            <>
              <div className="flex gap-2 p-2 border-b">
                <button type="button" aria-pressed={mode === 'rooms'} onClick={() => setMode('rooms')} className="rounded border px-3 py-2 text-sm">Tìm phòng</button>
                <button type="button" aria-pressed={mode === 'knowledge'} onClick={() => setMode('knowledge')} className="rounded border px-3 py-2 text-sm">Chính sách &amp; tiện ích</button>
              </div>
              {mode === 'knowledge' && <HotelKnowledgePanel />}
            </>
          )}
          <div className={isUnified || mode === 'rooms' ? 'contents' : 'hidden'}>
          {/* Chat Messages Body */}
          <div className="flex-1 overflow-y-auto p-4 space-y-4 bg-neutral-50">
            {messages.map((msg) => (
              <div
                key={msg.id}
                className={`flex flex-col ${
                  msg.sender === 'user' ? 'items-end' : 'items-start'
                }`}
              >
                {/* Message Bubble */}
                <div
                  className={`max-w-[90%] rounded-2xl px-4 py-3 text-sm leading-relaxed shadow-sm ${
                    msg.sender === 'user'
                      ? 'bg-[#EE0000] text-white rounded-br-xs'
                      : msg.sender === 'system'
                      ? msg.isError
                        ? 'bg-red-50 text-red-800 border border-red-200 rounded-xl'
                        : 'bg-amber-50 text-amber-800 border border-amber-200 rounded-xl'
                      : 'bg-white text-neutral-900 border border-neutral-200 rounded-bl-xs'
                  }`}
                >
                  {/* System Error Icon */}
                  {msg.sender === 'system' && (
                    <div className="flex items-center gap-1.5 font-semibold text-xs mb-1">
                      {msg.isError ? (
                        <>
                          <AlertTriangle className="w-3.5 h-3.5 text-red-600" />
                          <span>Thông báo lỗi</span>
                        </>
                      ) : (
                        <>
                          <Info className="w-3.5 h-3.5 text-amber-600" />
                          <span>Hệ thống</span>
                        </>
                      )}
                    </div>
                  )}

                  {/* Assistant Diagnostic Status Badge (NO_MATCH vs TEMP_UNAVAILABLE / INCOMPLETE_SEARCH) */}
                  {msg.sender === 'assistant' && msg.result?.status === 'NO_MATCH' && (
                    <div className="mb-2 inline-flex items-center gap-1.5 rounded-full border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-[11px] font-semibold text-amber-900">
                      <Info className="h-3 w-3 shrink-0 text-amber-700" aria-hidden="true" />
                      <span>Không tìm thấy phòng phù hợp</span>
                    </div>
                  )}
                  {msg.sender === 'assistant'
                    && (msg.result?.status === 'TEMP_UNAVAILABLE' || msg.result?.status === 'INCOMPLETE_SEARCH') && (
                    <div className="mb-2 inline-flex items-center gap-1.5 rounded-full border border-red-200 bg-red-50 px-2.5 py-0.5 text-[11px] font-semibold text-red-800">
                      <AlertTriangle className="h-3 w-3 shrink-0 text-red-600" aria-hidden="true" />
                      <span>Gián đoạn kiểm tra dữ liệu</span>
                    </div>
                  )}

                  <p className="whitespace-pre-line">{msg.text}</p>

                  {/* Quick Retry Action on TEMP_UNAVAILABLE / INCOMPLETE_SEARCH */}
                  {msg.sender === 'assistant'
                    && (msg.result?.status === 'TEMP_UNAVAILABLE' || msg.result?.status === 'INCOMPLETE_SEARCH')
                    && lastUserMessageText && (
                    <div className="mt-2.5 pt-2 border-t border-neutral-100">
                      <button
                        type="button"
                        disabled={isLoading || cooldownSeconds > 0}
                        onClick={() => handleSendMessage(lastUserMessageText)}
                        className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-300 bg-white px-3 py-1.5 text-xs font-semibold text-neutral-900 hover:bg-neutral-50 transition-colors disabled:opacity-50"
                      >
                        <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>Thử lại yêu cầu</span>
                      </button>
                    </div>
                  )}

                  {/* Group Inquiry Action Button when roomsCount > 1 */}
                  {(msg.text?.includes('Báo Giá Đoàn') || msg.result?.missingFields?.includes('roomsCount')) && (
                    <div className="mt-2.5 pt-2 border-t border-neutral-100 flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          if (onOpenGroupInquiry) {
                            onOpenGroupInquiry();
                          } else {
                            window.dispatchEvent(new CustomEvent('open-group-inquiry'));
                          }
                        }}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-red-50 hover:bg-red-100 text-[#EE0000] text-xs font-bold rounded-xl border border-red-200 transition-colors shadow-2xs cursor-pointer"
                      >
                        📋 Liên hệ Báo Giá Đoàn
                      </button>
                      <a
                        href="tel:19001234"
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-neutral-50 hover:bg-neutral-100 text-neutral-700 text-xs font-semibold rounded-xl border border-neutral-200 transition-colors"
                      >
                        📞 Hotline: 1900 1234
                      </a>
                    </div>
                  )}

                  {/* Recommendation Cards Section (hidden on ROOM_COMPARISON intent or when replaced by READY comparison matrix) */}
                  {msg.result?.recommendations && msg.result.recommendations.length > 0
                    && msg.intent !== 'ROOM_COMPARISON'
                    && msg.comparison?.status !== 'READY' && (
                    <div className="mt-3 pt-3 border-t border-neutral-100 space-y-3">
                      <div className="flex items-center justify-between text-xs text-neutral-500 font-medium">
                        <span>
                          Gợi ý phù hợp ({msg.result.recommendations.length} phòng)
                        </span>
                        {sessionId && (
                          <button
                            onClick={handleRefreshRecommendations}
                            disabled={isLoading}
                            className="text-[#EE0000] hover:underline flex items-center gap-1"
                          >
                            <RotateCcw className="w-3 h-3" />
                            Cập nhật giá
                          </button>
                        )}
                      </div>

                      <div className="space-y-3">
                        {msg.result.recommendations.map((rec) => (
                          <RoomRecommendationCard
                            key={rec.recommendationId}
                            recommendation={rec}
                            onViewDetails={(r) => {
                              if (msg.result?.criteria) {
                                onViewRoomDetails?.(r, msg.result.criteria);
                              }
                              handleClose();
                            }}
                          />
                        ))}
                      </div>

                      {/* Quick Compare Chips when 2+ rooms returned in unified mode */}
                      {isUnified && msg.result.recommendations.length >= 2 && (
                        <div className="pt-1 flex flex-wrap gap-1.5">
                          <button
                            type="button"
                            disabled={isLoading || cooldownSeconds > 0}
                            onClick={() => {
                              const ids = msg.result?.recommendations
                                ?.slice(0, 3)
                                .map((r) => r.room.hotelRoomTypeId);
                              handleSendMessage('So sánh các phòng này giúp tôi', undefined, ids);
                            }}
                            className="rounded-full border border-red-200 bg-red-50/70 hover:bg-red-100 px-3 py-1 text-xs font-medium text-[#EE0000] transition-colors disabled:opacity-50"
                          >
                            ⚖️ So sánh các phòng này
                          </button>
                          <button
                            type="button"
                            disabled={isLoading || cooldownSeconds > 0}
                            onClick={() => {
                              const ids = msg.result?.recommendations
                                ?.slice(0, 3)
                                .map((r) => r.room.hotelRoomTypeId);
                              handleSendMessage(
                                'So sánh giúp tôi, gia đình có con nhỏ nên chọn phòng nào?',
                                undefined,
                                ids
                              );
                            }}
                            className="rounded-full border border-neutral-200 bg-neutral-50 hover:bg-neutral-100 px-3 py-1 text-xs font-medium text-neutral-800 transition-colors disabled:opacity-50"
                          >
                            👨‍👩‍👧 Nhà có con nhỏ nên chọn phòng nào?
                          </button>
                        </div>
                      )}
                    </div>
                  )}

                  {/* Multi-Criteria Room Comparison Block */}
                  {msg.comparison && (msg.comparison.status === 'READY' || msg.result?.status !== 'NEED_INFO') && (
                    <RoomComparisonBlock
                      comparison={msg.comparison}
                      recommendations={msg.result?.recommendations}
                      onSelectRecommendation={(rec) => {
                        if (msg.result?.criteria) {
                          onViewRoomDetails?.(rec, msg.result.criteria);
                        }
                        handleClose();
                      }}
                    />
                  )}

                  {/* Result Warnings (Dev only) */}
                  {import.meta.env.DEV && msg.result?.warnings && msg.result.warnings.length > 0 && (
                    <div className="mt-2 text-xs text-amber-700 bg-amber-50 p-2 rounded border border-amber-200">
                      {msg.result.warnings.map((w, idx) => (
                        <p key={idx} className="flex items-center gap-1">
                          <AlertTriangle className="w-3 h-3 shrink-0" />
                          <span>{w}</span>
                        </p>
                      ))}
                    </div>
                  )}

                  {/* Knowledge Answer Block */}
                  {msg.knowledge && (
                    <KnowledgeAnswerBlock
                      knowledge={msg.knowledge}
                      disabled={isLoading || cooldownSeconds > 0}
                      onSelectHotelChoice={(hotelId) => {
                        const question = msg.knowledge?.policyQuestion || 'Chính sách khách sạn';
                        handleSendMessage(question, hotelId);
                      }}
                    />
                  )}
                </div>
              </div>
            ))}

            {/* Loading Indicator */}
            {isLoading && (
              <div className="flex items-center gap-2 text-neutral-500 text-xs py-2 px-3 bg-white rounded-xl border border-neutral-200 w-fit">
                <Sparkles className="w-4 h-4 text-[#EE0000] animate-spin" />
                <span>Tôi đang tìm phòng phù hợp nhất...</span>
              </div>
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Cooldown Banner */}
          {cooldownSeconds > 0 && (
            <div className="bg-amber-50 border-t border-amber-200 px-4 py-2 flex items-center justify-between text-xs text-amber-800">
              <div className="flex items-center gap-1.5">
                <Clock className="w-3.5 h-3.5 text-amber-600 animate-pulse" />
                <span>Bạn đang gửi yêu cầu quá nhanh. Vui lòng chờ:</span>
              </div>
              <span className="font-bold text-amber-900 bg-amber-200 px-2 py-0.5 rounded font-mono">
                {cooldownSeconds}s
              </span>
            </div>
          )}

          {showStarterPrompt && (
            <section
              id="room-advisor-input-hint"
              aria-label="Gợi ý yêu cầu tìm phòng"
              className="border-t border-red-100 bg-red-50/70 px-3 py-2.5"
            >
              <div className="flex items-center gap-1.5 text-xs font-semibold text-neutral-800">
                <Sparkles aria-hidden="true" className="h-3.5 w-3.5 text-red-600" />
                <span>Yêu cầu mẫu đầy đủ</span>
              </div>
              <div aria-label="Thông tin nên cung cấp" className="mt-1.5 flex flex-wrap gap-1.5">
                {REQUIRED_SEARCH_FIELDS.map((field) => (
                  <span
                    key={field}
                    className="rounded-full border border-red-100 bg-white px-2 py-0.5 text-[10px] font-medium text-neutral-600"
                  >
                    {field}
                  </span>
                ))}
              </div>
              <button
                type="button"
                onClick={handleUseStarterPrompt}
                aria-label="Điền yêu cầu mẫu đầy đủ"
                className="mt-2 w-full rounded-lg border border-red-200 bg-white px-3 py-2 text-left text-xs leading-relaxed text-neutral-700 transition-colors hover:border-red-400 hover:bg-red-50 focus:outline-none focus:ring-2 focus:ring-red-400"
              >
                “{starterPrompt}”
              </button>
            </section>
          )}

          {/* Input Footer */}
          <div className="p-3 bg-white border-t border-neutral-200 flex items-center gap-2">
            <label htmlFor="room-advisor-message" className="sr-only">
              Nhu cầu tìm phòng
            </label>
            <input
              id="room-advisor-message"
              ref={inputRef}
              type="text"
              value={inputMessage}
              onChange={(e) => setInputMessage(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  handleSendMessage();
                }
              }}
              placeholder={
                cooldownSeconds > 0
                  ? `Vui lòng đợi ${cooldownSeconds}s trước khi gửi tiếp...`
                  : 'Nhập nhu cầu: địa điểm, ngày nhận/trả, số khách, ngân sách...'
              }
              aria-describedby={showStarterPrompt ? 'room-advisor-input-hint' : undefined}
              disabled={isLoading || cooldownSeconds > 0}
              className="flex-1 bg-neutral-100 border border-neutral-200 rounded-xl px-3.5 py-2.5 text-sm text-neutral-900 placeholder:text-neutral-400 focus:outline-none focus:ring-2 focus:ring-[#EE0000] focus:bg-white transition-all disabled:opacity-50"
            />
            <button
              onClick={() => handleSendMessage()}
              disabled={!inputMessage.trim() || isLoading || cooldownSeconds > 0}
              aria-label="Gửi tin nhắn"
              className="bg-[#EE0000] hover:bg-red-700 disabled:bg-neutral-300 text-white p-2.5 rounded-xl transition-all shadow-sm focus:outline-none focus:ring-2 focus:ring-red-400"
            >
              <Send className="w-4 h-4" />
            </button>
          </div>
          </div>
        </div>
      )}
    </>
  );
};
