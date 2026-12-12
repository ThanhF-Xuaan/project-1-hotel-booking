import { expect, test, type Page } from '@playwright/test'

const PATH = '/ai/occupancy'
const HOTELS_API = '**/api/v1/ai/occupancy/hotels*'
const FORECAST_API = '**/api/v1/ai/occupancy?*'

const HOTELS = [
  { id: 7, name: 'SmartStay Hà Nội Grand', regionId: 16, activeRooms: 15 },
  { id: 10, name: 'SmartStay Hội An Ancient', regionId: 9, activeRooms: 11 },
  { id: 8, name: 'SmartStay Hạ Long Resort', regionId: 10, activeRooms: 0 },
]

function buildSamples(hotelId: number, capacityRooms: number) {
  const start = Date.UTC(2026, 3, 16) // 2026-04-16 -> 240 days to 2026-12-11
  return Array.from({ length: 240 }, (_, i) => {
    const date = new Date(start + i * 86400000).toISOString().slice(0, 10)
    const occupiedRooms = capacityRooms === 0 ? 0 : (i % 7 === 5 || i % 7 === 6 ? Math.min(capacityRooms, 6) : Math.min(capacityRooms, 3))
    return { hotelId, date, occupiedRooms, capacityRooms, coverage: 'COMPLETE' as const }
  })
}

function buildForecastResponse(hotelId: number) {
  const hotel = HOTELS.find(h => h.id === hotelId) ?? HOTELS[0]
  const samples = buildSamples(hotel.id, hotel.activeRooms)
  const ready = hotel.activeRooms > 0
  return {
    dataMode: 'AUTHORITATIVE' as const,
    businessData: true as const,
    hotelId: hotel.id,
    hotelName: hotel.name,
    regionId: hotel.regionId,
    activeRooms: hotel.activeRooms,
    notice: 'Dữ liệu lịch sử và dự báo được tổng hợp trực tiếp từ bảng bookings và room_instances trong PostgreSQL.',
    referenceInstant: '2026-12-12T11:30:00Z',
    history: {
      status: 'COMPLETE' as const,
      hotelId: hotel.id,
      fromInclusive: samples[0].date,
      toInclusive: samples.at(-1)!.date,
      asOf: '2026-12-12T11:30:00Z',
      dataMode: 'AUTHORITATIVE' as const,
      samples,
    },
    forecast: ready
      ? {
          status: 'FORECAST_READY' as const,
          hotelId: hotel.id,
          asOf: '2026-12-12T11:30:00Z',
          dataMode: 'AUTHORITATIVE' as const,
          model: 'SEASONAL_NAIVE_7' as const,
          modelVersion: 'u22-seasonal-naive-7-v1',
          rangeMethod: 'ROLLING_OUT_OF_SAMPLE_ABS_ERROR_P90' as const,
          residualRadiusPp: 4.5,
          points: Array.from({ length: 30 }, (_, i) => {
            const date = new Date(Date.UTC(2026, 11, 12 + i)).toISOString().slice(0, 10)
            const base = hotel.id === 7 ? 35 + (i % 5) : 52 + (i % 4)
            return {
              date,
              occupancyPercent: base,
              lowerPercent: Math.max(0, base - 4.5),
              upperPercent: Math.min(100, base + 4.5),
            }
          }),
        }
      : {
          status: 'INSUFFICIENT_COVERAGE' as const,
          hotelId: hotel.id,
          asOf: '2026-12-12T11:30:00Z',
          dataMode: 'AUTHORITATIVE' as const,
          model: null,
          modelVersion: null,
          rangeMethod: null,
          residualRadiusPp: null,
          points: [],
        },
  }
}

const envelope = (result: unknown) => ({ code: 200, message: 'ok', result })

async function signIn(page: Page, role = 'CHAIN_ADMIN') {
  const exp = Math.floor(Date.now() / 1000) + 3600
  const token = `header.${Buffer.from(JSON.stringify({ sub: 'u22-live-e2e', exp, realm_access: { roles: [role] } })).toString('base64url')}.signature`
  await page.addInitScript(jwt => {
    if (!sessionStorage.getItem('u22-live-e2e-seeded')) {
      localStorage.setItem('auth_token', jwt)
      sessionStorage.setItem('u22-live-e2e-seeded', 'true')
    }
  }, token)
}

test('loads active hotels from PostgreSQL, renders authoritative forecast/history, and handles 0-room hotel cleanly', async ({ page }) => {
  await signIn(page, 'CHAIN_ADMIN')
  const requestedHotels: string[] = []

  await page.route(HOTELS_API, route => {
    expect(route.request().method()).toBe('GET')
    return route.fulfill({ json: envelope(HOTELS) })
  })
  await page.route(FORECAST_API, route => {
    expect(route.request().method()).toBe('GET')
    const params = new URL(route.request().url()).searchParams
    expect([...params.keys()]).toEqual(['hotelId'])
    const id = params.get('hotelId')!
    requestedHotels.push(id)
    return route.fulfill({ json: envelope(buildForecastResponse(Number(id))) })
  })

  await page.goto(PATH)

  const select = page.getByLabel('Cơ sở khách sạn', { exact: true })
  await expect(select).toHaveValue('7')
  await expect(select.locator('option')).toHaveCount(3)
  await expect(page.getByRole('img', { name: /Lịch sử và dự báo/ })).toBeVisible()
  await expect(page.getByText('Lịch sử thực tế', { exact: true })).toBeVisible()
  await expect(page.getByText('Dự báo 30 ngày', { exact: true })).toBeVisible()
  await expect(page.getByText('12/12/2026', { exact: true })).toBeVisible()
  expect(requestedHotels).toEqual(['7'])

  // Switch to History tab
  await page.getByRole('button', { name: /Lịch sử đặt phòng PostgreSQL \(240 ngày\)/ }).click()
  await expect(page.getByText('Lịch sử đặt phòng thực tế trong PostgreSQL (240 ngày)')).toBeVisible()

  // Switch to 0-room hotel -> INSUFFICIENT_COVERAGE without crashing or fabricating predictions
  await select.selectOption('8')
  await page.getByRole('button', { name: /Bảng dự báo 30 ngày tới \(0 ngày\)/ }).click()
  await expect(page.getByRole('status')).toContainText('Chưa đủ dữ liệu để dự báo')
  await expect(page.getByTestId('occupancy-forecast-line')).toHaveAttribute('d', '')

  // Reload button triggers fresh fetch for current hotel
  await page.getByRole('button', { name: 'Tải lại số liệu', exact: true }).click()
  await expect.poll(() => requestedHotels.filter(id => id === '8').length).toBeGreaterThanOrEqual(2)
})

test('late response from previous hotel cannot overwrite current selection', async ({ page }) => {
  await signIn(page, 'CHAIN_ADMIN')
  let releaseHotel7!: () => void
  const gate = new Promise<void>(resolve => { releaseHotel7 = resolve })

  await page.route(HOTELS_API, route => route.fulfill({ json: envelope(HOTELS) }))
  await page.route(FORECAST_API, async route => {
    const id = Number(new URL(route.request().url()).searchParams.get('hotelId'))
    if (id === 7) await gate
    await route.fulfill({ json: envelope(buildForecastResponse(id)) }).catch(() => {})
  })

  await page.goto(PATH)
  const select = page.getByLabel('Cơ sở khách sạn', { exact: true })
  await expect(select).toHaveValue('7')
  await select.selectOption('10')
  await expect(page.getByText('11 phòng hoạt động')).toBeVisible()
  releaseHotel7()
  await expect(select).toHaveValue('10')
  await expect(page.getByText('11 phòng hoạt động')).toBeVisible()
})

for (const [status, expectedText] of [
  [403, 'Bạn không có quyền truy cập chức năng dự báo tỷ lệ lấp đầy'],
  [404, 'Không tìm thấy cơ sở khách sạn đang hoạt động'],
  [503, 'Dịch vụ dự báo tỷ lệ lấp đầy tạm thời chưa sẵn sàng'],
  [500, 'Không tải được dữ liệu dự báo tỷ lệ lấp đầy hợp lệ'],
] as const) {
  test(`handles HTTP ${status} safely without leaking backend text and supports retry`, async ({ page }) => {
    await signIn(page, 'CHAIN_ADMIN')
    let failing = true

    await page.route(HOTELS_API, route => route.fulfill({ json: envelope(HOTELS) }))
    await page.route(FORECAST_API, route =>
      route.fulfill(
        failing
          ? { status, json: { code: status, message: '<script>SECRET-SQL-ERROR</script>' } }
          : { json: envelope(buildForecastResponse(7)) },
      ),
    )

    await page.goto(PATH)
    await expect(page.getByRole('alert')).toContainText(expectedText)
    await expect(page.getByText('SECRET-SQL-ERROR', { exact: false })).toHaveCount(0)
    await expect(page.getByRole('img', { name: /Lịch sử và dự báo/ })).toHaveCount(0)

    failing = false
    await page.getByRole('button', { name: 'Thử tải lại', exact: true }).click()
    await expect(page.getByRole('img', { name: /Lịch sử và dự báo/ })).toBeVisible()
  })
}

test('rejects malformed payload without rendering chart or fabricated metrics', async ({ page }) => {
  await signIn(page, 'CHAIN_ADMIN')
  await page.route(HOTELS_API, route => route.fulfill({ json: envelope(HOTELS) }))
  await page.route(FORECAST_API, route => {
    const broken = buildForecastResponse(7)
    // @ts-expect-error intentional malformed dataMode for negative E2E verification
    broken.dataMode = 'SYNTHETIC'
    return route.fulfill({ json: envelope(broken) })
  })

  await page.goto(PATH)
  await expect(page.getByRole('alert')).toContainText('Không tải được dữ liệu dự báo tỷ lệ lấp đầy hợp lệ')
  await expect(page.getByRole('img', { name: /Lịch sử và dự báo/ })).toHaveCount(0)
})

test('anonymous user is redirected to login without calling live occupancy endpoints', async ({ page }) => {
  let apiCalls = 0
  page.on('request', req => {
    if (req.url().includes('/api/v1/ai/occupancy')) apiCalls++
  })

  await page.goto(PATH)
  await expect(page).toHaveURL(/\/login$/)
  expect(apiCalls).toBe(0)
})
