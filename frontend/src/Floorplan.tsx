import { useEffect, useState } from 'react'
import { Plus, Layers3, Maximize2, Minimize2, TriangleAlert } from 'lucide-react'
import { Blueprint } from './Blueprint'
import { format, instruments, zoneIcons } from './model'
import type { Sandbox, Zone, Reading, Kind } from './telemetry'

import { Placement } from './Placement'

export type Selection = { zone: Zone; sensorId?: number }
type Props = {
  data: Sandbox; readings: Map<number, Reading>; selected: Selection
  replay: boolean; disabled: boolean; kind?: Kind
  change: (kind?: Kind) => void
  place: (zone: Zone, x: number, y: number) => void
  select: (next: Selection) => void
}
export function Floorplan({ data, readings, selected, select, replay, disabled, kind, change, place }: Props) {
  const [expanded, setExpanded] = useState(false)
  useEffect(() => {
    if (!expanded && !kind) return
    function escape(event: KeyboardEvent) {
      if (event.key !== 'Escape' || document.querySelector('dialog[open]')) return
      change()
      setExpanded(false)
    }
    window.addEventListener('keydown', escape)
    return () => window.removeEventListener('keydown', escape)
  }, [expanded, kind, change])

  return <section className={'panel map flex flex-col ' + (expanded ? 'expanded' : '')}>
    <div className="panel-head">
      <Layers3/> Warehouse floorplan
      <div className="ml-auto"/>
      {!replay && !kind && <button className="link flex items-center gap-1" disabled={disabled} onClick={() => change('TEMP')}><Plus/>Add Sensor</button>}
      <button className="icon" onClick={() => setExpanded(!expanded)}
        aria-label={expanded ? 'Exit expanded view' : 'Expand floorplan'}>
        {expanded ? <Minimize2/> : <Maximize2/>}
      </button>
    </div>
    {kind && <Placement kind={kind} change={change}/>}
    <div className="drawing flex-1">
      <div className="zones" style={{
        gridTemplateColumns: `repeat(${data.floorplan.widthCols}, 1fr)`,
        gridTemplateRows: `repeat(${data.floorplan.heightRows}, 1fr)`,
      }}>
        {data.zones.map(zone => {
          const Icon = zoneIcons[zone.zoneType]
          const sensors = data.sensors.filter(s => s.zoneId === zone.id)
          const temp = sensors.find(s => s.sensorType === 'TEMP')
          const heat = temp && readings.get(temp.id)?.value
          const fault = replay ? sensors.some(s => readings.get(s.id)?.faultContext) : data.activeFaults.some(f => f.zoneId === zone.id)
          const active = selected.zone.id === zone.id
          return <div key={zone.id} className={`zone ${zone.zoneType} ${active ? 'selected' : ''}`}
            style={{ gridColumn: `${zone.gridX + 1} / span ${zone.gridW}`,
              gridRow: `${zone.gridY + 1} / span ${zone.gridH}` }}>
            <Blueprint type={zone.zoneType}/>
            <div className="absolute inset-0 bg-red-500" style={{opacity: Math.min(.35,
              (fault ? .1 : 0) + Math.max(0, (heat ?? zone.targetTempC) - zone.targetTempC) * .025)}}/>
            <button disabled={!!kind} className="absolute inset-0" aria-pressed={active} onClick={() => select({ zone })}>
              <span className="zone-name"><Icon/>{zone.name}</span>
              {fault && <span className="fault-mark"><TriangleAlert/> Fault</span>}
            </button>
            {kind ? <div className="tiles" style={{gridTemplateColumns: `repeat(${zone.gridW},1fr)`}}>
              {Array.from({length:zone.gridW * zone.gridH}, (_, index) => {
                const x = index % zone.gridW
                const y = Math.floor(index / zone.gridW)
                const occupied = sensors.some(s => s.gridX === x && s.gridY === y)
                return <button key={index} disabled={disabled || occupied}
                  aria-label={zone.name + ' tile ' + x + ', ' + y} onClick={() => place(zone,x,y)}>
                  {occupied ? '●' : <Plus/>}
                </button>
              })}
            </div> : sensors.map(s => {
              const sample = readings.get(s.id)
              const [Symbol, name] = instruments[s.sensorType]
              const value = format(s, sample)
              const tight = sensors.some(other => other.id !== s.id &&
                Math.abs(other.gridX - s.gridX) < 4 && Math.abs(other.gridY - s.gridY) <= 1)
              return <button key={s.id} title={s.label + ' · ' + name + ' · ' + value} aria-label={s.label + ': ' + value}
                aria-pressed={s.id === selected.sensorId}
                className={'node ' + (tight ? 'compact ' : '') + (sample?.status ?? s.status)}
                style={{left: `clamp(${tight ? 12 : 58}px, ${100 * (s.gridX + 0.5) / zone.gridW}%, calc(100% - ${tight ? 12 : 58}px))`,
                  top: `calc(36px + (100% - 40px) * ${(s.gridY + 0.5) / zone.gridH})`}}
                onClick={() => select({zone, sensorId: s.id})}>
                <Symbol/><span>{value}</span><i/>
              </button>
            })}
          </div>
        })}
      </div>
    </div>
    <div className="legend flex items-center justify-center flex-wrap">
      {['Normal', 'Warning', 'Critical', 'Offline'].map(s =>
        <span className={s.toUpperCase()} key={s}><i/>{s}</span>)}
    </div>
  </section>
}
