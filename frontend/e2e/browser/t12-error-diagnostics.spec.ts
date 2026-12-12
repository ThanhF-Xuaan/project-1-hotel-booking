import { test, expect, type Page } from '@playwright/test';

async function openAdvisor(page: Page) {
  await page.goto('/e2e/fixtures/t12-knowledge.html');
  await page.getByRole('button', { name: 'Mở Trợ lý Tìm phòng AI' }).click();
}

async function send(page: Page, message: string) {
  await page.getByPlaceholder(/Nhập nhu cầu/).fill(message);
  await page.getByLabel('Gửi tin nhắn').click();
}

test('NO_MATCH capacity diagnosis shows clear badge, exact room limit reason, and group booking CTA', async ({ page }) => {
  const diagnosticReply =
    'Chưa tìm thấy phòng phù hợp với yêu cầu 2 người lớn, 2 trẻ em (tổng 4 khách). ' +
    'Các hạng phòng hiện có tại SmartStay Hà Nội Grand chỉ hỗ trợ tối đa 1 trẻ em/phòng và tổng tối đa 3 khách/phòng.\n' +
    'Gợi ý điều chỉnh:\n' +
    '• Nếu đặt 1 phòng: Giảm xuống tối đa 1 trẻ em/phòng (tổng không quá 3 khách/phòng).\n' +
    '• Nếu đi đông hơn sức chứa 1 phòng: tách thành 2 phòng (nhấn [Liên hệ Báo Giá Đoàn] hoặc chia thành 2 lượt đặt riêng).';

  await page.route('**/room-advisor/converse', route =>
    route.fulfill({
      json: {
        code: 200,
        result: {
          contractVersion: '2.1-proposed',
          requestId: 'req-no-match',
          sessionId: '00000000-0000-4000-8000-000000000011',
          sessionVersion: 1,
          intent: 'SEARCH_ONLY',
          advisor: {
            contractVersion: '2.0',
            requestId: 'req-no-match',
            sessionId: '00000000-0000-4000-8000-000000000011',
            sessionVersion: 1,
            status: 'NO_MATCH',
            reply: diagnosticReply,
            recommendations: [],
          },
        },
      },
    }),
  );

  await openAdvisor(page);
  await send(page, 'tìm phòng ở hà nội từ 14/12/2026 đến 16/12/2026 cho 2 người lớn và 2 trẻ em');

  await expect(page.getByText('Không tìm thấy phòng phù hợp', { exact: true })).toBeVisible();
  await expect(page.getByText(/tối đa 1 trẻ em\/phòng/)).toBeVisible();
  await expect(page.getByText(/tổng tối đa 3 khách\/phòng/)).toBeVisible();
  await expect(page.getByRole('button', { name: /Liên hệ Báo Giá Đoàn/ })).toBeVisible();
});

test('TEMP_UNAVAILABLE shows outage badge and working retry button for the last user prompt', async ({ page }) => {
  const sentMessages: string[] = [];
  await page.route('**/room-advisor/converse', route => {
    const body = route.request().postDataJSON() as { message: string };
    sentMessages.push(body.message);
    if (sentMessages.length === 1) {
      return route.fulfill({
        json: {
          code: 200,
          result: {
            contractVersion: '2.1-proposed',
            requestId: 'req-temp-1',
            sessionId: '00000000-0000-4000-8000-000000000012',
            sessionVersion: 1,
            intent: 'SEARCH_ONLY',
            advisor: {
              contractVersion: '2.0',
              requestId: 'req-temp-1',
              sessionId: '00000000-0000-4000-8000-000000000012',
              sessionVersion: 1,
              status: 'TEMP_UNAVAILABLE',
              reply: 'Chưa kiểm tra được đầy đủ các phương án (2/6 hạng phòng gặp gián đoạn khi lấy dữ liệu giá/tồn phòng từ hệ thống lõi).',
              recommendations: [],
            },
          },
        },
      });
    }
    return route.fulfill({
      json: {
        code: 200,
        result: {
          contractVersion: '2.1-proposed',
          requestId: 'req-temp-2',
          sessionId: '00000000-0000-4000-8000-000000000012',
          sessionVersion: 2,
          intent: 'SEARCH_ONLY',
          advisor: {
            contractVersion: '2.0',
            requestId: 'req-temp-2',
            sessionId: '00000000-0000-4000-8000-000000000012',
            sessionVersion: 2,
            status: 'RESULTS',
            reply: 'Có thể xem chi tiết các phương án phòng (1 phòng phù hợp).',
            recommendations: [],
          },
        },
      },
    });
  });

  await openAdvisor(page);
  const prompt = 'Tìm phòng Hà Nội ngày mai ở 2 đêm cho 2 người lớn';
  await send(page, prompt);

  await expect(page.getByText('Gián đoạn kiểm tra dữ liệu', { exact: true })).toBeVisible();
  const retryBtn = page.getByRole('button', { name: 'Thử lại yêu cầu', exact: true });
  await expect(retryBtn).toBeVisible();

  await retryBtn.click();
  await expect(page.getByText(/1 phòng phù hợp/)).toBeVisible();
  expect(sentMessages).toEqual([prompt, prompt]);
});

test('HTTP 503 displays actionable guidance message', async ({ page }) => {
  await page.route('**/room-advisor/converse', route => route.fulfill({ status: 503, json: {} }));

  await openAdvisor(page);
  await send(page, 'Tìm phòng Hà Nội ngày mai ở 2 đêm cho 2 người lớn');

  await expect(page.getByText(/Dịch vụ tư vấn tạm thời gián đoạn/)).toBeVisible();
  await expect(page.getByText(/Gợi ý:/)).toBeVisible();
});
