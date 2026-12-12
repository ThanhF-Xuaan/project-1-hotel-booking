import axios, { type AxiosError } from 'axios';
import type { ApiResponse } from '../../../core/api/types';
import type {
  AdvisorChatRequestDto,
  AdvisorRefreshRequestDto,
  AdvisorResultDto,
  AdvisorClientError,
  UnifiedAdvisorRequest,
  UnifiedAdvisorResult,
  KnowledgeCitation,
} from '../types/roomAdvisor.types';

const rawBaseUrl =
  import.meta.env.VITE_API_URL || import.meta.env.VITE_API_BASE_URL || '';
const API_BASE_URL = rawBaseUrl.replace(/\/api\/?$/, '');

/**
 * Dedicated Axios client for Room Advisor.
 * Configured strictly with `withCredentials: true` to support anonymous `t12_session` HttpOnly cookie.
 */
const advisorClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 45000,
});

/**
 * Normalizes API errors into structured AdvisorClientError.
 */
function handleAdvisorError(error: unknown): never {
  if (axios.isAxiosError(error)) {
    const axiosErr = error as AxiosError<{
      code?: number;
      message?: string;
      error?: {
        reason?: string;
        retryable?: boolean;
        contractVersion?: string;
      };
    }>;

    const status = axiosErr.response?.status;
    const data = axiosErr.response?.data;
    const headers = axiosErr.response?.headers;

    // HTTP 429: Rate Limited
    if (status === 429) {
      let retryAfter = 10;
      const rawHeader = headers ? (headers['retry-after'] || headers['Retry-After']) : null;
      if (rawHeader) {
        const parsed = parseInt(String(rawHeader), 10);
        if (!isNaN(parsed) && parsed > 0) {
          retryAfter = parsed;
        }
      }

      const clientError: AdvisorClientError = {
        code: 429,
        reason: 'RATE_LIMITED',
        message: `Bạn đang gửi yêu cầu quá nhanh. Vui lòng đợi ${retryAfter} giây trước khi gửi tiếp.`,
        isRateLimited: true,
        retryAfterSeconds: retryAfter,
      };
      throw clientError;
    }

    // HTTP 404: Session Expired / Not Found vs Endpoint Not Found
    if (status === 404) {
      if (data?.error?.reason === 'SESSION_NOT_FOUND' || data?.error?.reason === 'SESSION_SECURITY_ERROR') {
        const clientError: AdvisorClientError = {
          code: 404,
          reason: 'SESSION_NOT_FOUND',
          message: 'Phiên trò chuyện đã hết hạn. Hệ thống đang tự động bắt đầu phiên mới.',
          isSessionExpired: true,
        };
        throw clientError;
      }
      const clientError: AdvisorClientError = {
        code: 404,
        reason: 'ENDPOINT_NOT_FOUND',
        message: 'Không tìm thấy máy chủ Trợ lý AI (HTTP 404). Vui lòng kiểm tra kết nối API backend.',
      };
      throw clientError;
    }

    // HTTP 409: Session Version Conflict
    if (status === 409) {
      const clientError: AdvisorClientError = {
        code: 409,
        reason: 'SESSION_VERSION_CONFLICT',
        message: 'Dữ liệu phiên có thay đổi đồng thời. Đang đồng bộ lại phiên làm việc...',
        isSessionConflict: true,
      };
      throw clientError;
    }

    // HTTP 400: Invalid Request
    if (status === 400) {
      const clientError: AdvisorClientError = {
        code: 400,
        reason: data?.error?.reason || 'INVALID_REQUEST',
        message:
          data?.message ||
          'Yêu cầu chưa đúng định dạng. Gợi ý: nhập ngắn gọn địa điểm, ngày nhận/trả phòng và số người lớn (tối đa 2.000 ký tự).',
      };
      throw clientError;
    }

    // HTTP 403: Scope Denied
    if (status === 403) {
      const clientError: AdvisorClientError = {
        code: 403,
        reason: data?.error?.reason || 'SCOPE_DENIED',
        message:
          data?.message ||
          'Phạm vi tìm kiếm không được phép. Gợi ý: chọn khách sạn hoặc khu vực đang mở bán công khai.',
      };
      throw clientError;
    }

    // HTTP 503: Upstream Unavailable
    if (status === 503) {
      const clientError: AdvisorClientError = {
        code: 503,
        reason: data?.error?.reason || 'UPSTREAM_UNAVAILABLE',
        message:
          data?.message ||
          'Dịch vụ tư vấn tạm thời gián đoạn. Gợi ý: vui lòng thử lại sau vài giây hoặc tìm trực tiếp trên thanh tìm kiếm chính.',
      };
      throw clientError;
    }

    // Timeout / Network failure without HTTP response
    if (!status) {
      const isTimeout = axiosErr.code === 'ECONNABORTED';
      const clientError: AdvisorClientError = {
        code: 503,
        reason: isTimeout ? 'REQUEST_TIMEOUT' : 'NETWORK_ERROR',
        message: isTimeout
          ? 'Yêu cầu xử lý quá thời gian chờ. Gợi ý: nhấn gửi lại hoặc làm mới phiên trò chuyện.'
          : 'Không thể kết nối đến máy chủ Trợ lý AI. Gợi ý: kiểm tra kết nối mạng và thử lại.',
      };
      throw clientError;
    }

    // Standard business or upstream error
    const message =
      data?.message ||
      'Không thể xử lý yêu cầu lúc này. Gợi ý: vui lòng thử gửi lại hoặc làm mới phiên trò chuyện.';
    const clientError: AdvisorClientError = {
      code: status || 500,
      reason: data?.error?.reason || 'UNKNOWN_ERROR',
      message,
    };
    throw clientError;
  }

  throw {
    code: 500,
    message: error instanceof Error ? error.message : 'Lỗi không xác định khi giao tiếp với AI Advisor.',
  } as AdvisorClientError;
}

/**
 * Gửi tin nhắn ngôn ngữ tự nhiên đến Trợ lý AI Tìm Phòng (T12)
 */
type AdvisorRequestOptions = { signal?: AbortSignal };

export function sendAdvisorChat(request: AdvisorChatRequestDto, options?: AdvisorRequestOptions): Promise<AdvisorResultDto>;
export function sendAdvisorChat(message: string, sessionId?: string, sessionVersion?: number, options?: AdvisorRequestOptions): Promise<AdvisorResultDto>;
export async function sendAdvisorChat(
  requestOrMessage: AdvisorChatRequestDto | string,
  sessionOrOptions?: string | AdvisorRequestOptions,
  sessionVersion?: number,
  options?: AdvisorRequestOptions
): Promise<AdvisorResultDto> {
  const requestOptions = typeof requestOrMessage === 'string' ? options : sessionOrOptions as AdvisorRequestOptions | undefined;
  const sessionId = typeof sessionOrOptions === 'string' ? sessionOrOptions : undefined;
  const payload: AdvisorChatRequestDto =
    typeof requestOrMessage === 'string'
      ? {
          contractVersion: '2.0',
          message: requestOrMessage,
          ...(sessionId ? { sessionId } : {}),
          ...(typeof sessionVersion === 'number' ? { expectedSessionVersion: sessionVersion } : {}),
        }
      : requestOrMessage;

  try {
    const res = await advisorClient.post<ApiResponse<AdvisorResultDto>>(
      '/api/v1/public/ai/room-advisor/chat',
      payload,
      { signal: requestOptions?.signal }
    );
    return res.data.result;
  } catch (err) {
    return handleAdvisorError(err);
  }
}

/**
 * Làm mới trạng thái phiên tư vấn AI
 */
export function sendAdvisorRefresh(request: AdvisorRefreshRequestDto, options?: AdvisorRequestOptions): Promise<AdvisorResultDto>;
export function sendAdvisorRefresh(sessionId: string, sessionVersion?: number, options?: AdvisorRequestOptions): Promise<AdvisorResultDto>;
export async function sendAdvisorRefresh(
  requestOrSessionId: AdvisorRefreshRequestDto | string,
  versionOrOptions?: number | AdvisorRequestOptions,
  options?: AdvisorRequestOptions
): Promise<AdvisorResultDto> {
  const requestOptions = typeof requestOrSessionId === 'string' ? options : versionOrOptions as AdvisorRequestOptions | undefined;
  const sessionVersion = typeof versionOrOptions === 'number' ? versionOrOptions : undefined;
  const payload: AdvisorRefreshRequestDto =
    typeof requestOrSessionId === 'string'
      ? {
          contractVersion: '2.0',
          sessionId: requestOrSessionId,
          ...(typeof sessionVersion === 'number' ? { expectedSessionVersion: sessionVersion } : {}),
        }
      : requestOrSessionId;

  try {
    const res = await advisorClient.post<ApiResponse<AdvisorResultDto>>(
      '/api/v1/public/ai/room-advisor/refresh',
      payload,
      { signal: requestOptions?.signal }
    );
    return res.data.result;
  } catch (err) {
    return handleAdvisorError(err);
  }
}

/**
 * Gửi tin nhắn đến luồng hội thoại hợp nhất (Unified Conversational Flow - /converse)
 */
export async function sendUnifiedChat(
  request: UnifiedAdvisorRequest,
  options?: AdvisorRequestOptions
): Promise<UnifiedAdvisorResult> {
  try {
    const res = await advisorClient.post<ApiResponse<UnifiedAdvisorResult>>(
      '/api/v1/public/ai/room-advisor/converse',
      request,
      { signal: options?.signal }
    );

    const result = res.data.result;
    const knowledge = result?.knowledge;
    if (knowledge && (knowledge.state === 'ANSWERED' || (knowledge as unknown as Record<string, unknown>).state === 'GROUNDED_ANSWER')) {
      const isGrounded = knowledge.result?.status === 'GROUNDED_ANSWER' || (knowledge as unknown as Record<string, unknown>).state === 'GROUNDED_ANSWER';
      if (isGrounded) {
        const citations = knowledge.result?.citations ?? (knowledge as unknown as { citations?: KnowledgeCitation[] }).citations;
        const invalidCitations = !citations || citations.length === 0;
        const crossHotelLeak =
          knowledge.hotelId != null &&
          citations?.some((c) => c.hotelId != null && c.hotelId !== knowledge.hotelId);
        if (invalidCitations || crossHotelLeak) {
          result.knowledge = {
            ...knowledge,
            state: 'UNAVAILABLE',
            result: {
              status: 'RAG_TEMP_UNAVAILABLE',
              answer: 'Không thể xác thực nguồn trích dẫn cho câu trả lời chính sách.',
              citations: [],
            },
          };
        }
      }
    }

    const comparison = result?.comparison;
    if (comparison?.staticDescriptionCitations && comparison.staticDescriptionCitations.length > 0) {
      const allowedHotelIds = new Set(comparison.items.map((item) => item.hotelId));
      const invalidComparisonCitation = comparison.staticDescriptionCitations.some(
        (c) => c.hotelId == null || !allowedHotelIds.has(c.hotelId)
      );
      if (invalidComparisonCitation) {
        result.comparison = {
          ...comparison,
          staticDescriptionCitations: [],
          items: comparison.items.map((item) => ({
            ...item,
            staticAreaAndLayout: undefined,
          })),
        };
      }
    }

    return result;
  } catch (err) {
    return handleAdvisorError(err);
  }
}
