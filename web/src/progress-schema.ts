export { isEditionDate } from './edition.ts'

export const progressEndpoint = '/api/progress'
export const progressBatchSize = 100

export function isSyncKey(value: unknown): value is string {
  return typeof value === 'string' && /^[a-f0-9]{64}$/.test(value)
}

export function hex(bytes: Uint8Array): string {
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}
