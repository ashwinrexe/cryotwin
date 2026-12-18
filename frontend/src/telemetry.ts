import { useEffect, useState } from 'react'

export type Kind = 'TEMP' | 'DOOR' | 'POWER' | 'COMPRESSOR' | 'HUMIDITY'
export type Status = 'NORMAL' | 'WARNING' | 'CRITICAL' | 'OFFLINE'
export type FaultType = 'COOLING_FAILURE' | 'DOOR_STUCK_OPEN' | 'POWER_SPIKE' | 'PACKET_DROP'
export type Zone = {
  id: number; name: string; zoneType: 'FREEZER' | 'CHILLER' | 'LOADING_DOCK' | 'POWER_ROOM'
  targetTempC: number; gridX: number; gridY: number; gridW: number; gridH: number
}
export type Sensor = {
  id: number; zoneId: number; label: string; sensorType: Kind; gridX: number; gridY: number
  status: Status; unit: string; warningThreshold: number; criticalThreshold: number
}
export type Fault = { id: number; zoneId: number; faultType: FaultType; expiresAt: string | null }
export type Control = { paused: boolean; speed: number }
export type Reading = { sensorId: number; value: number | null; status: Status; dropped: boolean; faultContext: FaultType | null }
export type Incident = {
  id: number; zoneId: number; sensorId: number; message: string
  severity: 'WARNING' | 'CRITICAL'; state: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED'
  createdAt: string; acknowledgedAt: string | null; resolvedAt: string | null
}
export type Frame = { recordedAt: string; readings: Reading[] }
export type Replay = { frames: Frame[]; incidents: Incident[] }

export function history(from: Date, to: Date, signal?: AbortSignal) {
  const query = new URLSearchParams({ from: from.toISOString(), to: to.toISOString() })
  return request<Replay>('replay?' + query, undefined, signal)
}

export function mergeIncidents(existing: Incident[], incoming: Incident[]) {
  if (!incoming.length) return existing
  const byId = new Map(existing.map(event => [event.id, event]))
  for (const event of incoming) byId.set(event.id, event)
  return [...byId.values()].sort((a,b) => b.id - a.id)
}

type Live = { incidents: Incident[]; control: Control; readings: Reading[]; activeFaults: Fault[] }
export type Sandbox = Live & {
  floorplan: { name: string; widthCols: number; heightRows: number }
  zones: Zone[]; sensors: Sensor[]
}
type Tick = Live & { recordedAt: string }

export const base = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/+$/, '')
const socketUrl = import.meta.env.VITE_WS_URL || base.replace(/^http/, 'ws') + '/ws/telemetry'

export async function request<T>(path: string, body?: unknown, signal?: AbortSignal, method = 'POST'): Promise<T> {
  const response = await fetch(base + '/api/' + path, {
    signal: signal ?? AbortSignal.timeout(15000),
    ...(body !== undefined && {
      method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new Error(problem?.message || 'Request failed (' + response.status + ')')
  }
  return response.json()
}

export function useTelemetry() {
  const [data, setData] = useState<Sandbox>()
  const [frames, setFrames] = useState<Frame[]>([])
  const [connected, setConnected] = useState(false)
  const [lastTick, setLastTick] = useState<string>()

  useEffect(() => {
    let disposed = false
    let attempts = 0
    let socket: WebSocket | undefined
    let timer: number
    const abort = new AbortController()

    function retry() {
      if (disposed) return
      window.clearTimeout(timer)
      setConnected(false)
      timer = window.setTimeout(connect, Math.min(30000, 1000 * 2 ** attempts++))
    }

    async function connect() {
      try {
        // Reload metadata on every reconnect, including edits made while disconnected.
        const snapshot = await request<Sandbox>('sandbox', undefined,
          AbortSignal.any([abort.signal, AbortSignal.timeout(75000)]))
        if (disposed) return
        setData(snapshot)
        const ws = socket = new WebSocket(socketUrl)
        const now = new Date()
        // Merge the backfill with any frames received before the query finishes.
        void history(new Date(+now - 61000), now, abort.signal).then(result => {
          if (disposed || socket !== ws) return
          setFrames(current => {
            const unique = new Map([...result.frames, ...current].map(f => [f.recordedAt, f]))
            return [...unique.values()].sort((a,b) => Date.parse(a.recordedAt) - Date.parse(b.recordedAt)).slice(-60)
          })
        }).catch(() => { /* A cold start can still populate the graph from live ticks. */ })
        const watchdog = () => {
          window.clearTimeout(timer)
          timer = window.setTimeout(() => ws.close(), 12000)
        }
        watchdog()
        ws.onclose = retry
        ws.onerror = () => ws.close()
        ws.onmessage = event => {
          if (disposed) return
          try {
            const tick: Tick = JSON.parse(event.data)
            const { readings, activeFaults, control } = tick
            if (!Array.isArray(readings) || !Array.isArray(activeFaults) || !control) throw Error()
            setData(old => old && ({
              ...old, incidents: mergeIncidents(old.incidents, tick.incidents), activeFaults, control, readings: control.paused ? old.readings : readings,
            }))
            if (!control.paused && readings.length) {
              setFrames(old => [...old.slice(-59), { recordedAt: tick.recordedAt, readings }])
            }
            setLastTick(tick.recordedAt)
            setConnected(true)
            attempts = 0
            watchdog()
          } catch {
            ws.close()
          }
        }
      } catch {
        retry()
      }
    }
    // Acknowledgements from other browsers are REST-only. Reconcile the shared feed
    // without overwriting changes received on the socket while a fetch is in flight.
    const refresh = window.setInterval(async () => {
      if (socket?.readyState !== WebSocket.OPEN || document.hidden) return
      const started = Date.now()
      try {
        const events = await request<Incident[]>('incidents', undefined,
          AbortSignal.any([abort.signal, AbortSignal.timeout(10000)]))
        if (disposed) return
        setData(old => {
          if (!old) return old
          const newer = old.incidents.filter(e =>
            Date.parse(e.resolvedAt ?? e.acknowledgedAt ?? e.createdAt) >= started)
          return { ...old, incidents: mergeIncidents(events, newer) }
        })
      } catch {
        // Keep streaming committed changes and retry on the next interval.
      }
    }, 30000)
    function offline() {
      setConnected(false)
      socket?.close()
    }
    window.addEventListener('offline', offline)
    void connect()
    return () => {
      window.removeEventListener('offline', offline)
      window.clearInterval(refresh)
      disposed = true
      abort.abort()
      window.clearTimeout(timer)
      socket?.close()
    }
  }, [])

  return { data, setData, frames, connected, lastTick }
}
