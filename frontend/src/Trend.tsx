import { CartesianGrid, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { Frame, Sensor } from './telemetry'
import { utc } from './Replay'

export default function Trend({ frames, sensor }: { frames: Frame[]; sensor: Sensor }) {
  const points = frames.map(frame => ({
    time: utc(frame.recordedAt),
    value: frame.readings.find(r => r.sensorId === sensor.id)?.value ?? null,
  }))
  if (!points.length) return <div className="empty h-full">Waiting for readings…</div>
  return <ResponsiveContainer width="100%" height="100%" minWidth={0}>
    <LineChart data={points} margin={{ right: 10, left: 0, top: 10, bottom: 0 }}>
      <CartesianGrid vertical={false} stroke="#243140"/>
      <XAxis dataKey="time" minTickGap={35} tickMargin={7} height={25} tickLine={false}
        axisLine={false} tick={{fontSize:10,fill:'#94a8bd'}}/>
      <YAxis width={46} tickCount={4} axisLine={false} tickLine={false} tick={{fontSize:10,fill:'#94a8bd'}}
        domain={['auto','auto']} tickFormatter={n => String(+n.toFixed(2))}/>
      <Tooltip isAnimationActive={false} contentStyle={{background:'#101721',borderColor:'#42536a',borderRadius:6}}/>
      <ReferenceLine y={sensor.warningThreshold} stroke="#ffbb48" strokeDasharray="5 4" ifOverflow="extendDomain"/>
      <ReferenceLine y={sensor.criticalThreshold} stroke="#ff606a" strokeDasharray="5 4" ifOverflow="extendDomain"/>
      <Line dataKey="value" name={sensor.label} unit={' ' + sensor.unit} stroke="#58e0fa" strokeWidth={2}
        isAnimationActive={false} dot={points.length < 3 ? { r: 3 } : false} type={sensor.sensorType === 'DOOR' ? 'stepAfter' : 'linear'}/>
    </LineChart>
  </ResponsiveContainer>
}
