import { useEffect, useRef, useState } from 'react'
import { Check, X, TriangleAlert } from 'lucide-react'
import type { Sandbox, FaultType } from './telemetry'
import { faults } from './model'

export type Injection = { zoneId: number; faultType: FaultType; durationSeconds?: number }
type Props = {
  zoneId: number; data: Sandbox; pending: boolean; connected: boolean; resetError: () => void; error: string
  close: () => void; submit: (input: Injection) => void
}

export function FaultDialog({ zoneId, data, pending, connected, resetError, error, close, submit }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [zone, setZone] = useState(zoneId)
  const [type, setType] = useState<FaultType>('COOLING_FAILURE')
  const [duration, setDuration] = useState(0)
  useEffect(() => {
    const el = dialog.current!
    el.showModal()
    return () => el.close()
  }, [])
  const duplicate = data.activeFaults.some(f => f.zoneId === zone && f.faultType === type)
  const required = { COOLING_FAILURE: 'COMPRESSOR', DOOR_STUCK_OPEN: 'DOOR',
    POWER_SPIKE: 'POWER', PACKET_DROP: null }[type]
  const missing = !data.sensors.some(s => s.zoneId === zone && (!required || s.sensorType === required))
  const blocked = pending || !connected || duplicate || missing
  return <dialog ref={dialog} aria-labelledby="dialog-title" onCancel={e => { if (pending) e.preventDefault(); else close() }}
    onClick={e => { if (!pending && e.target === dialog.current) close() }}>
    <form onSubmit={e => { e.preventDefault(); if (!blocked) submit({ zoneId: zone, faultType: type, durationSeconds: duration || undefined }) }}>
      <header className="flex items-center justify-between">
        <h2 id="dialog-title">Inject fault</h2>
        <button type="button" className="icon" aria-label="Close dialog" disabled={pending} onClick={close}><X/></button>
      </header>
      <label>Target zone
        <select disabled={pending} value={zone} onChange={e => { resetError(); setZone(Number(e.target.value)) }}>
          {data.zones.map(z => <option key={z.id} value={z.id}>{z.name}</option>)}
        </select>
      </label>
      <fieldset disabled={pending}><legend>Fault type</legend>
        {(Object.keys(faults) as FaultType[]).map(key => {
          const [Icon, name, description] = faults[key]
          return <button type="button" className="choice" aria-pressed={type === key} key={key} onClick={() => { resetError(); setType(key) }}>
            <Icon/><span>{name}<small>{description}</small></span>{type === key && <Check className="ml-auto"/>}
          </button>
        })}
      </fieldset>
      <label>Duration
        <select disabled={pending} value={duration} onChange={e => { resetError(); setDuration(Number(e.target.value)) }}>
          <option value={0}>Until manually cleared</option>
          {[15,30,60,120,300].map(s => <option value={s} key={s}>{s} seconds</option>)}
        </select>
      </label>
      {data.control.paused && <p>Simulation paused. Timed faults can expire before you resume.</p>}
      <p role="alert">{!connected ? 'Waiting for the telemetry connection…' : duplicate ? 'This fault is already active in the selected zone.' :
        missing ? `Choose a zone with a ${required ? required.toLowerCase() + ' ' : ''}sensor.` : error}</p>
      <footer className="flex gap-3 justify-end">
        <button type="button" className="btn" disabled={pending} onClick={close}>Cancel</button>
        <button disabled={blocked} className="btn inject"><TriangleAlert/>{pending ? 'Injecting…' : 'Inject Fault'}</button>
      </footer>
    </form>
  </dialog>
}
