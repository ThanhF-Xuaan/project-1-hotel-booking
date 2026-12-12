import { z } from 'zod'
import apiClient from '../../../core/api/client'
import { displayDate, occupancyPercent } from './occupancyDemoService'

export { displayDate, occupancyPercent }

const date = z.string().regex(/^\d{4}-\d{2}-\d{2}$/).refine(value =>
  Number.isFinite(Date.parse(`${value}T00:00:00Z`)) && new Date(`${value}T00:00:00Z`).toISOString().slice(0, 10) === value)
const isoInstant = z.string().min(10).refine(value => Number.isFinite(Date.parse(value)))
const percent = z.number().min(0).max(100)

const hotelOptionSchema = z.object({
  id: z.number().int().positive(),
  name: z.string().min(1),
  regionId: z.number().int().positive(),
  activeRooms: z.number().int().nonnegative(),
})

const hotelListSchema = z.array(hotelOptionSchema)

const sampleSchema = z.object({
  hotelId: z.number().int().positive(),
  date,
  occupiedRooms: z.number().int().nonnegative().nullable(),
  capacityRooms: z.number().int().nonnegative().nullable(),
  coverage: z.enum(['COMPLETE', 'MISSING']),
}).refine(row => row.coverage === 'MISSING'
  ? row.occupiedRooms === null && row.capacityRooms === null
  : row.occupiedRooms !== null && row.capacityRooms !== null && row.occupiedRooms <= row.capacityRooms)

const pointSchema = z.object({
  date,
  occupancyPercent: percent,
  lowerPercent: percent,
  upperPercent: percent,
}).refine(row => row.lowerPercent <= row.occupancyPercent && row.occupancyPercent <= row.upperPercent)

const liveResponseSchema = z.object({
  dataMode: z.literal('AUTHORITATIVE'),
  businessData: z.literal(true),
  hotelId: z.number().int().positive(),
  hotelName: z.string().min(1),
  regionId: z.number().int().positive(),
  activeRooms: z.number().int().nonnegative(),
  notice: z.string(),
  referenceInstant: isoInstant,
  history: z.object({
    status: z.enum(['COMPLETE', 'PARTIAL']),
    hotelId: z.number().int().positive(),
    fromInclusive: date,
    toInclusive: date,
    asOf: isoInstant,
    dataMode: z.literal('AUTHORITATIVE'),
    samples: z.array(sampleSchema).min(1).max(500),
  }),
  forecast: z.object({
    status: z.enum([
      'FORECAST_READY',
      'BASELINE_FALLBACK',
      'INSUFFICIENT_COVERAGE',
      'INVALID_REQUEST',
      'ACCESS_DENIED',
      'DEPENDENCY_UNAVAILABLE',
    ]),
    hotelId: z.number().int().positive(),
    asOf: isoInstant.nullable(),
    dataMode: z.literal('AUTHORITATIVE').nullable(),
    model: z.enum(['SEASONAL_NAIVE_7', 'RIDGE_TREND_WEEKDAY']).nullable(),
    modelVersion: z.string().max(80).nullable(),
    rangeMethod: z.enum(['ROLLING_OUT_OF_SAMPLE_ABS_ERROR_P90', 'CAUSAL_WEEKLY_DIFFERENCE_ABS_ERROR_P90']).nullable(),
    residualRadiusPp: z.number().finite().nonnegative().nullable(),
    points: z.array(pointSchema).max(30),
  }),
})

export type OccupancyHotelOption = z.infer<typeof hotelOptionSchema>
export type OccupancyLiveData = z.infer<typeof liveResponseSchema>

function nextDay(value: string): string {
  return new Date(Date.parse(`${value}T00:00:00Z`) + 86400000).toISOString().slice(0, 10)
}

function validateLiveResponse(raw: unknown, expectedHotelId: number): OccupancyLiveData {
  const value = liveResponseSchema.parse(raw)
  const { history, forecast } = value
  const ready = forecast.status === 'FORECAST_READY' || forecast.status === 'BASELINE_FALLBACK'
  if (value.hotelId !== expectedHotelId
    || history.hotelId !== expectedHotelId
    || forecast.hotelId !== expectedHotelId
    || history.samples[0].date !== history.fromInclusive
    || history.samples.at(-1)?.date !== history.toInclusive
    || history.samples.some((row, i, rows) => row.hotelId !== expectedHotelId || (i > 0 && row.date !== nextDay(rows[i - 1].date)))
    || (history.status === 'COMPLETE' && history.samples.some(row => row.coverage === 'MISSING'))
    || (ready && (forecast.points.length !== 30 || !forecast.model || !forecast.modelVersion || !forecast.rangeMethod
      || forecast.residualRadiusPp === null || forecast.dataMode !== 'AUTHORITATIVE' || forecast.asOf === null
      || forecast.points.some((row, i, rows) => row.date !== nextDay(i === 0 ? history.toInclusive : rows[i - 1].date))))
    || (!ready && (forecast.points.length !== 0 || forecast.model !== null || forecast.residualRadiusPp !== null))) {
    throw new Error('Invalid live occupancy response')
  }
  return value
}

export const occupancyLiveService = {
  async listHotels(signal: AbortSignal): Promise<OccupancyHotelOption[]> {
    const response = await apiClient.get<unknown>('/api/v1/ai/occupancy/hotels', { signal })
    if (response.code !== 200) throw new Error('Invalid occupancy hotels envelope')
    return hotelListSchema.parse(response.result)
  },

  async get(hotelId: number, signal: AbortSignal): Promise<OccupancyLiveData> {
    const response = await apiClient.get<unknown>('/api/v1/ai/occupancy', { params: { hotelId }, signal })
    if (response.code !== 200) throw new Error('Invalid occupancy envelope')
    return validateLiveResponse(response.result, hotelId)
  },
}
