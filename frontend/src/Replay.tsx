import { useEffect, useMemo, useRef, useState } from 'react'
import { Pause, Play, RefreshCw } from 'lucide-react'
import { history, type Replay, type Incident } from './telemetry'

export const utc = (instant: string) => instant.slice(11,19)
const inputTime = (ms: number) => new Date(ms).toISOString().slice(0,19)

function incidentAt(event: Incident, time: number): Incident {
  const warning = event.escalatedAt && Date.parse(event.escalatedAt) > time
  const ack = warning ? event.warningAcknowledgedAt : event.acknowledgedAt
  const state = event.resolvedAt && Date.parse(event.resolvedAt) <= time ? 'RESOLVED'
    : ack && Date.parse(ack) <= time ? 'ACKNOWLEDGED' : 'OPEN'
  return warning
    ? { ...event, state, severity: 'WARNING', message: event.warningMessage ?? event.message, acknowledgedAt: ack }
    : { ...event, state }
}

export function useReplay() {
  const [record, setRecord] = useState<Replay>()
  const [index, setIndex] = useState(0)
  const [playing, setPlaying] = useState(false)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const pending = useRef<AbortController | null>(null)
  const frames = record?.frames
  const frame = frames?.[index]

  useEffect(() => {
    if (!playing || !frames) return
    if (index >= frames.length - 1) {
      setPlaying(false)
      return
    }
    const timer = setTimeout(() => setIndex(i => i + 1), 1000)
    return () => clearTimeout(timer)
  }, [index, playing, frames])

  function seek(i: number) {
    setPlaying(false)
    setIndex(i)
  }

  async function load(start: string, end: string) {
    pending.current?.abort()
    const controller = pending.current = new AbortController()
    setFrom(start)
    setTo(end)
    setError('')
    setLoading(true)
    setRecord({ frames: [], incidents: [] })
    seek(0)
    try {
      const first = new Date(start + 'Z')
      const last = new Date(end + 'Z')
      if (!(first < last) || +last - +first > 3600000) throw Error('Choose a UTC window up to one hour long.')
      const result = await history(first, last, AbortSignal.any([controller.signal, AbortSignal.timeout(30000)]))
      if (controller.signal.aborted) return
      if (!result.frames.length) throw Error('No readings in this window. Try the last five minutes.')
      setRecord(result)
    } catch (e) {
      if (!controller.signal.aborted) setError(e instanceof Error ? e.message : 'Unable to load replay')
    } finally {
      if (!controller.signal.aborted) setLoading(false)
    }
  }

  function recent(at = Date.now()) {
    return load(inputTime(at - 300000), inputTime(at + 1000))
  }

  function exit() {
    pending.current?.abort()
    setRecord(undefined)
    seek(0)
  }

  // Derive every visible state from the cursor, including when seeking backwards.
  const incidents: Incident[] = []
  if (record && frame) {
    const time = Date.parse(frame.recordedAt)
    for (const event of record.incidents) {
      if (Date.parse(event.createdAt) > time) continue
      incidents.push(incidentAt(event, time))
    }
    incidents.reverse()
  }
  return { record, frame, index, incidents, playing, error, loading, from, to,
    setFrom, setTo, load, recent, exit, seek, toggle() {
      if (!playing && frames && index === frames.length - 1) setIndex(0)
      setPlaying(!playing)
    } }
}

export function ReplayBar({ replay: r }: { replay: ReturnType<typeof useReplay> }) {
  const markers = useMemo(() => {
    if (!r.record?.frames.length) return []
    const { frames, incidents } = r.record
    const times = frames.map(f => Date.parse(f.recordedAt))
    // Both the initial breach and escalation can be visited directly.
    const transitions = incidents.flatMap(event => {
      const start = Date.parse(event.createdAt)
      const entries = [{ start, incident: incidentAt(event, start) }]
      if (event.escalatedAt) entries.push({ start: Date.parse(event.escalatedAt), incident: event })
      return entries
    }).sort((a,b) => a.start - b.start)
    const groups = new Map<number, Incident[]>()
    let at = 0
    for (const { start, incident } of transitions) {
      if (start < times[0]) continue
      while (at < times.length && times[at] < start) at++
      if (at === times.length) break
      const group = groups.get(at) ?? []
      group.push(incident)
      groups.set(at, group)
    }
    return Array.from(groups)
  }, [r.record])
  if (!r.record) return null
  const { frames } = r.record
  const last = frames.length - 1
  return <section className="panel replay">
    <form className="window" onSubmit={e => { e.preventDefault(); void r.load(r.from, r.to) }}>
      <label>From · UTC<input type="datetime-local" required step="1" value={r.from} onChange={e => r.setFrom(e.target.value)}/></label>
      <label>To · UTC<input type="datetime-local" required step="1" value={r.to} onChange={e => r.setTo(e.target.value)}/></label>
      <button className="btn" disabled={r.loading}>Load window</button>
      <button className="btn" type="button" onClick={() => r.recent()}><RefreshCw/>Last 5 min</button>
      <small className="ml-auto">Live simulation continues independently</small>
    </form>
    {r.loading && <small role="status">Loading recorded telemetry…</small>}
    {r.error && <div className="notice" role="alert">{r.error}</div>}
    {r.frame && <div className="transport">
      <button className="btn" onClick={r.toggle} disabled={last < 1}>{r.playing ? <Pause/> : <Play/>}{r.playing ? 'Pause' : 'Play'}</button>
      <div className="track">
        {markers.map(([at, group]) => {
          const label = group.map(event => event.message).join(', ')
          const level = group.some(e => e.severity === 'CRITICAL') ? 'CRITICAL' : 'WARNING'
          return <button key={at} title={utc(frames[at].recordedAt) + ' · ' + label}
            aria-label={'Jump to ' + label} onClick={() => r.seek(at)}
            className={'marker ' + level} style={{left: (100 * at / Math.max(last, 1)) + '%'}}/>
        })}
        <input type="range" aria-label="Replay timeline" min={0} max={last} value={r.index}
          onChange={e => r.seek(Number(e.target.value))}/>
      </div>
      <output>{utc(r.frame.recordedAt)} UTC <small>Frame {r.index + 1} / {frames.length}</small></output>
    </div>}
    {markers.filter(([at]) => at === r.index).map(([at, events]) =>
      <div key={at} role="status" className="alert-pop">
        {events.map(e => <span className={e.severity} key={e.id}><i/>{e.message}</span>)}
      </div>)}
  </section>
}
