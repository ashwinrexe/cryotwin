import { instruments } from './model'
import type { Kind, Zone } from './telemetry'

export function defaults(kind: Kind, zone: Zone) {
  const [warningThreshold, criticalThreshold] = {
    TEMP: [zone.targetTempC + 3, zone.targetTempC + 6],
    HUMIDITY: [85,95], DOOR: [0.5,1], COMPRESSOR: [3100,3500],
    POWER: [12000,15000],
  }[kind]
  return { warningThreshold, criticalThreshold }
}

export function Placement({ kind, change }: { kind: Kind; change: (type?: Kind) => void }) {
  return <div className="placement">
    <select aria-label="New sensor type" value={kind} onChange={e => change(e.target.value as Kind)}>
      {Object.entries(instruments).map(([key, [, name]]) => <option key={key} value={key}>{name}</option>)}
    </select>
    <span>Choose an empty tile to place the sensor.</span>
    <button className="link ml-auto" onClick={() => change()}>Cancel</button>
  </div>
}
