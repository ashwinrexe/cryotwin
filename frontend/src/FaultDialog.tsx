import { useEffect, useRef, useState } from 'react'
import { Check, X, TriangleAlert } from 'lucide-react'
import type { Sandbox, FaultType } from './telemetry'
import { faults } from './model'

export type Injection = { zoneId: number; faultType: FaultType; durationSeconds?: number }
type Props = {
  zoneId: number; data: Sandbox; pending: boolean; error: string
  close: () => void; submit: (input: Injection) => void
}

export function FaultDialog({ zoneId, data, pending, error, close, submit }: Props) {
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
  const noPower = type === 'POWER_SPIKE' && !data.sensors.some(s => s.zoneId === zone && s.sensorType === 'POWER')
  return <dialog ref={dialog} aria-labelledby="dialog-title" onCancel={close}
    onClick={e => { if (e.target === dialog.current) close() }}>
    <form onSubmit={e => { e.preventDefault(); submit({ zoneId: zone, faultType: type, durationSeconds: duration || undefined }) }}>
      <header className="flex items-center justify-between">
        <h2 id="dialog-title">Inject fault</h2>
        <button type="button" className="icon" aria-label="Close dialog" onClick={close}><X/></button>
      </header>
      <label>Target zone
        <select value={zone} onChange={e => setZone(Number(e.target.value))}>
          {data.zones.map(z => <option key={z.id} value={z.id}>{z.name}</option>)}
        </select>
      </label>
      <fieldset><legend>Fault type</legend>
        {(Object.keys(faults) as FaultType[]).map(key => {
          const [Icon, name, description] = faults[key]
          return <button type="button" className="choice" aria-pressed={type === key} key={key} onClick={() => setType(key)}>
            <Icon/><span>{name}<small>{description}</small></span>{type === key && <Check className="ml-auto"/>}
          </button>
        })}
      </fieldset>
      <label>Duration
        <select value={duration} onChange={e => setDuration(Number(e.target.value))}>
          <option value={0}>Until manually cleared</option>
          {[15,30,60,120,300].map(s => <option value={s} key={s}>{s} seconds</option>)}
        </select>
      </label>
      {data.control.paused && <p>Simulation paused. Timed faults can expire before you resume.</p>}
      <p role="alert">{duplicate ? 'This fault is already active in the selected zone.' :
        noPower ? 'Choose a zone with a power sensor.' : error}</p>
      <footer className="flex gap-3 justify-end">
        <button type="button" className="btn" onClick={close}>Cancel</button>
        <button disabled={pending || duplicate || noPower} className="btn inject"><TriangleAlert/>Inject Fault</button>
      </footer>
    </form>
  </dialog>
}
