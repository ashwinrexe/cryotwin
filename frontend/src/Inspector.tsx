import { lazy, Suspense, useState } from 'react'
import { Activity, Bell, Check, Download } from 'lucide-react'
import { base, type Frame, type Sensor, type Sandbox, type Incident, type Zone } from './telemetry'
import { format, instruments, zoneIcons } from './model'
import { utc } from './Replay'

const Trend = lazy(() => import('./Trend'))
export type Limits = Pick<Sensor,'warningThreshold'|'criticalThreshold'>

function Thresholds({ sensor, save, disabled }: {
  sensor: Sensor; save: (limits: Limits) => void; disabled: boolean
}) {
  const [warn, setWarn] = useState(String(sensor.warningThreshold))
  const [crit, setCrit] = useState(String(sensor.criticalThreshold))
  const valid = warn !== '' && crit !== '' && +warn < +crit
  const changed = +warn !== sensor.warningThreshold || +crit !== sensor.criticalThreshold
  return <form className="thresholds" onSubmit={e => {
    e.preventDefault()
    if (valid && changed) save({ warningThreshold: +warn, criticalThreshold: +crit })
  }}>
    <label className="WARNING">Warning<input type="number" required step="any" value={warn} onChange={e => setWarn(e.target.value)}/></label>
    <label className="CRITICAL">Critical<input type="number" required step="any" value={crit} onChange={e => setCrit(e.target.value)}/></label>
    <button className="btn" disabled={disabled || !changed || !valid}>Save</button>
    {!valid && <small role="alert">Warning must be below critical.</small>}
  </form>
}

type Props = {
  data: Sandbox; zone: Zone; sensorId?: number; frames: Frame[]; replay: boolean; disabled: boolean
  select: (zoneId: number, sensorId: number) => void
  save: (sensor: Sensor, limits: Limits) => void
  acknowledge: (event: Incident) => void
}
export function Inspector({ data, zone, sensorId, frames, replay, disabled, select, save, acknowledge }: Props) {
  const sensors = data.sensors.filter(s => s.zoneId === zone.id)
  const sensor = sensors.find(s => s.id === sensorId) ?? sensors.find(s => s.sensorType === 'TEMP') ?? sensors[0]
  const sample = data.readings.find(r => r.sensorId === sensor?.id)
  const Icon = zoneIcons[zone.zoneType]
  const [severity, setSeverity] = useState('')
  const events = data.incidents.filter(e => !severity || e.severity === severity)
  const open = data.incidents.filter(e => e.state === 'OPEN').length
  return <aside className="flex flex-col gap-4 min-w-0">
    <section className="panel">
      <div className="panel-head"><Activity/>Sensor inspector<small className="ml-auto">{replay ? 'Replay' : 'Last 60 readings'}</small></div>
      <div className={'details ' + zone.zoneType}>
        <div className="zone-info">
          <div className="zone-icon"><Icon/></div>
          <div><h2>{zone.name}</h2><small>Target {zone.targetTempC}°C</small></div>
          {sensor && <b className={'reading ' + (sample?.status ?? 'OFFLINE')}><i/>{format(sensor, sample)}</b>}
        </div>
        {sensor ? <>
          <select aria-label="Inspect sensor" value={sensor.id} onChange={e => select(zone.id, Number(e.target.value))}>
            {sensors.map(s => <option key={s.id} value={s.id}>{instruments[s.sensorType][1]} · {s.label} ({s.unit})</option>)}
          </select>
          <div className="trend"><Suspense fallback={<small>Loading chart…</small>}>
            <Trend frames={frames} sensor={sensor}/>
          </Suspense></div>
          {replay ? <small>Current limits · Warning {sensor.warningThreshold} / Critical {sensor.criticalThreshold} {sensor.unit}</small>
            : <Thresholds key={[sensor.id,sensor.warningThreshold,sensor.criticalThreshold].join(':')}
                sensor={sensor} save={limits => save(sensor, limits)} disabled={disabled}/>}
        </> : <small>No sensors in this zone.</small>}
      </div>
    </section>
    <section className="panel flex flex-col flex-1">
      <div className="panel-head"><Bell/>Incidents<span className="count">{open} open</span></div>
      <div className="feed-controls">
        <select aria-label="Filter severity" value={severity} onChange={e => setSeverity(e.target.value)}>
          <option value="">All severities</option><option value="CRITICAL">Critical</option><option value="WARNING">Warning</option>
        </select>
        {!replay && <a className="btn" href={base + '/api/incidents/export.csv' + (severity ? '?severity=' + severity : '')}>
          <Download/>Export CSV</a>}
      </div>
      <div className="feed" aria-live="polite">
        {!events.length && <div className="empty"><Check/>No incidents to show</div>}
        {events.map(e => <article key={e.id} className={e.severity}>
          <div className="flex items-center gap-2"><i/><strong>{e.severity.toLowerCase()}</strong>
            <small>{utc(e.createdAt)} UTC</small><small className="ml-auto">{e.state.toLowerCase()}</small></div>
          <button className="event-name" onClick={() => select(e.zoneId, e.sensorId)}>{e.message}</button>
          <div className="flex justify-between items-center"><small>{data.zones.find(z => z.id === e.zoneId)?.name}</small>
            {!replay && e.state === 'OPEN' && <button className="link" disabled={disabled} onClick={() => acknowledge(e)}>Acknowledge</button>}
          </div>
        </article>)}
      </div>
    </section>
  </aside>
}
