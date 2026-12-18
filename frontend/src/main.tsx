import { useState } from 'react'
import { createRoot } from 'react-dom/client'
import {
  Activity, Clock3, History, Pause, Play, Radio, RotateCcw, Snowflake,
  TriangleAlert, X, Warehouse, LoaderCircle,
} from 'lucide-react'
import { mergeIncidents, request, useTelemetry, type Control, type Fault, type Sensor,
  type Kind, type Zone, type Incident, type Sandbox } from './telemetry'
import { Floorplan } from './Floorplan'
import { faults, instruments } from './model'
import { FaultDialog, type Injection } from './FaultDialog'
import { Inspector, type Limits } from './Inspector'
import { defaults } from './Placement'
import { ReplayBar, useReplay, utc } from './Replay'
import './styles.css'
import './dashboard.css'

function App() {
  const { data: live, setData, notifyPeers, connected, lastTick, frames } = useTelemetry()
  const replay = useReplay()
  const [snapshot, setSnapshot] = useState<Sandbox>()
  const historical = !!replay.record
  const devices = new Map<number, Sensor>()
  const estimated = new Set<number>()
  if (replay.frame) {
    for (const config of replay.record?.configurations ?? []) {
      if (Date.parse(config.recordedAt) > Date.parse(replay.frame.recordedAt)) break
      devices.set(config.sensor.id, config.sensor)
      if (config.estimated) estimated.add(config.sensor.id)
      else estimated.delete(config.sensor.id)
    }
  }
  const data = historical && snapshot ? {
    ...snapshot, readings: replay.frame?.readings ?? [], incidents: replay.incidents, activeFaults: [],
    sensors: replay.frame?.readings.flatMap(r => {
      const sensor = devices.get(r.sensorId) ?? snapshot.sensors.find(s => s.id === r.sensorId)
      return sensor ? [{ ...sensor, status: r.status }] : []
    }) ?? [],
  } : live
  const [zoneId, setZoneId] = useState<number>()
  const [sensorId, setSensorId] = useState<number>()
  const [kind, setKind] = useState<Kind>()
  const [dialog, setDialog] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const zone = data?.zones.find(z => z.id === zoneId) ?? data?.zones[0]
  const close = () => { setDialog(false); setError('') }
  const disabled = pending || !connected

  function select(id: number, device?: number) {
    setZoneId(id)
    setSensorId(device)
  }
  function mode(useHistory: boolean) {
    setError('')
    setKind(undefined)
    if (useHistory) {
      setSnapshot(live)
      void replay.recent(lastTick ? Date.parse(lastTick) : Date.now())
    } else {
      replay.exit()
      setSnapshot(undefined)
    }
  }

  async function run(action: () => Promise<void>) {
    setPending(true)
    setError('')
    try {
      await action()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to reach simulator')
    } finally {
      setPending(false)
    }
  }
  const change = (input: Partial<Control>) => run(async () => {
    const control = await request<Control>('simulation/control', input)
    setData(old => old && ({ ...old, control }))
  })
  const inject = (input: Injection) => run(async () => {
    const fault = await request<Fault>('faults/inject', input)
    setData(old => old && ({ ...old, activeFaults: [...old.activeFaults.filter(f => f.id !== fault.id), fault] }))
    const target = { COOLING_FAILURE: 'COMPRESSOR', DOOR_STUCK_OPEN: 'DOOR',
      POWER_SPIKE: 'POWER', PACKET_DROP: 'TEMP' }[input.faultType]
    const affected = live?.sensors.find(s => s.zoneId === input.zoneId && s.sensorType === target)
    select(input.zoneId, affected?.id)
    close()
  })
  const clear = (id?: number) => run(async () => {
    const result = await request<Fault | Fault[]>(id ? 'faults/' + id + '/clear' : 'faults/clear-all', {})
    const cleared = new Set((Array.isArray(result) ? result : [result]).map(f => f.id))
    setData(old => old && ({ ...old, activeFaults: old.activeFaults.filter(f => !cleared.has(f.id)) }))
  })
  const save = (s: Sensor, limits: Limits) => run(async () => {
    const saved = await request<Sensor>('sensors/' + s.id, limits, undefined, 'PATCH')
    notifyPeers()
    setData(old => old && ({ ...old, sensors: old.sensors.map(item => item.id === s.id ? saved : item) }))
  })
  const place = (area: Zone, gridX: number, gridY: number) => run(async () => {
    if (!kind) return
    const match = live?.sensors.find(s => s.zoneId === area.id && s.sensorType === kind)
    const sensor = await request<Sensor>('sensors', {
      zoneId: area.id, sensorType: kind, gridX, gridY,
      label: instruments[kind][1] + ' ' + (gridX + 1) + '–' + (gridY + 1),
      ...(match ? {warningThreshold: match.warningThreshold, criticalThreshold: match.criticalThreshold} : defaults(kind, area)),
    })
    notifyPeers()
    setData(old => old && ({ ...old, sensors: [...old.sensors.filter(s => s.id !== sensor.id), sensor] }))
    setKind(undefined)
    select(area.id, sensor.id)
  })
  const acknowledge = (event: Incident) => run(async () => {
    const saved = await request<Incident>('incidents/' + event.id + '/acknowledge', {})
    notifyPeers()
    setData(old => old && ({ ...old, incidents: mergeIncidents(old.incidents, [saved]) }))
  })

  const readings = new Map(data?.readings.map(r => [r.sensorId, r]))
  const paused = data?.control.paused
  const time = historical ? replay.frame?.recordedAt : lastTick
  const visibleFrames = replay.record?.frames.slice(Math.max(0,replay.index - 59), replay.index + 1) ?? frames
  return <>
    <header className="mast">
      <div className="wrap flex items-center">
        <div className="brand"><Snowflake/>Cryo<span>Twin</span></div>
        <span className="site hidden sm:flex items-center gap-2"><Warehouse/>{data?.floorplan.name ?? 'Cold-Storage Sandbox'}</span>
        <span className={'connection ml-auto ' + (connected ? 'NORMAL' : 'WARNING')}>
          <i/>{connected ? 'Connected' : 'Reconnecting'}
        </span>
        <span className="clock hidden md:flex items-center gap-2"><Clock3/>{time ? utc(time) : '--:--:--'} UTC</span>
      </div>
    </header>
    {!data || !zone ?
      <div className="min-h-[60vh] flex flex-col gap-4 items-center justify-center text-slate-400" role="status">
        <LoaderCircle className="animate-spin text-cyan-300"/>Connecting to sandbox…
        <small>The simulator may take a minute to start.</small>
      </div> :
      <main className="wrap">
        <div className="toolbar">
          <nav className="modes" aria-label="Telemetry mode">
            <button disabled={pending} aria-pressed={!historical} onClick={() => mode(false)}><Activity/>Live Telemetry</button>
            <button disabled={pending} aria-pressed={historical} onClick={() => !historical && mode(true)}><History/>Incident Replay</button>
          </nav>
          {!historical && <div className="controls">
            <button className="btn" disabled={disabled} onClick={() => change({ paused: !paused })}>
              {paused ? <Play/> : <Pause/>}{paused ? 'Resume' : 'Pause'}
            </button>
            <div className="speeds" role="group" aria-label="Simulation speed">
              {[1,2,5].map(speed => <button key={speed} aria-pressed={speed === data.control.speed}
                disabled={disabled} onClick={() => change({ speed })}>{speed}x</button>)}
            </div>
            <div className="divider"/>
            <button className="btn" disabled={disabled || !data.activeFaults.length} onClick={() => clear()}>
              <RotateCcw/>Clear Faults
            </button>
            <button className="btn inject" disabled={disabled} onClick={() => { setKind(undefined); setError(''); setDialog(true) }}>
              <TriangleAlert/>Inject Fault
            </button>
          </div>}
        </div>
        <ReplayBar replay={replay}/>
        {historical && data.sensors.some(s => estimated.has(s.id)) &&
          <p role="status">Older readings use estimated sensor positions and limits.</p>}
        {!connected && !historical && <p className="notice" role="status">Reconnecting · Displaying last known readings</p>}
        {error && !dialog && <div className="notice flex justify-between" role="alert">{error}
          <button onClick={() => setError('')} aria-label="Dismiss error"><X/></button></div>}
        {!!data.activeFaults.length && <div className="faults">
          {data.activeFaults.map(f => <button className="btn" key={f.id} disabled={disabled} onClick={() => clear(f.id)}
            aria-label={'Clear ' + faults[f.faultType][1] + ' in ' + data.zones.find(z => z.id === f.zoneId)?.name}>
            <TriangleAlert/>{data.zones.find(z => z.id === f.zoneId)?.name} · {faults[f.faultType][1]}<X/>
          </button>)}
        </div>}
        {(!historical || replay.frame) && <>
          <div className="workspace">
            <Floorplan data={data} readings={readings} selected={{zone, sensorId}}
              replay={historical} disabled={disabled} kind={kind} change={setKind} place={place}
              select={next => select(next.zone.id, next.sensorId)}/>
            <Inspector data={data} frames={visibleFrames} zone={zone} sensorId={sensorId}
              replay={historical} disabled={disabled} select={select} save={save} acknowledge={acknowledge}/>
          </div>
          <footer className="summary"><Radio/>{data.sensors.length} sensors <span>·</span> {data.zones.length} zones
            <span className="ml-auto">{historical ? 'Recorded telemetry' : paused ? 'Paused' : '1s refresh'}</span></footer>
        </>}
        {dialog && <FaultDialog zoneId={zone.id} data={data} error={error} close={close} pending={pending} connected={connected} resetError={() => setError('')} submit={inject}/>}
      </main>}
  </>
}

createRoot(document.getElementById('root')!).render(<App/>)
