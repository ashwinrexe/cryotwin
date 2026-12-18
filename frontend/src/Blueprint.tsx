import type { Zone } from './telemetry'

function Rack({ x, y }: { x: number; y: number }) {
  return <g transform={`translate(${x} ${y})`}>
    <rect width="115" height="28" rx="2" fill="currentColor" fillOpacity=".1" />
    {[0, 1, 2, 3].map(i => <g key={i} transform={`translate(${i * 28 + 3} 3)`}>
      <rect width="25" height="22" />
      <path d="M0 0l25 22M0 22L25 0" opacity=".7"/>
    </g>)}
  </g>
}

function Fan({ x }: { x: number }) {
  return <g transform={`translate(${x} 140)`}>
    <rect x="-28" y="-28" width="56" height="56" rx="4" fill="currentColor" fillOpacity=".1" />
    <circle r="23"/><circle r="20"/><circle r="4"/>
    {[0,90,180,270].map(a => <path key={a} transform={`rotate(${a})`}
      d="M-2 -4 Q-13 -18 0 -18 Q12 -18 2 -4Z" fill="currentColor" fillOpacity=".45"/>)}
  </g>
}

function Dock() {
  return <g>
    {[36, 164, 292].map(x => <g key={x} transform={`translate(${x} 60)`}>
      <path d="M0 175V0h94v175" strokeDasharray="6 5" />
      <path d="M1 164h92" strokeWidth="8" strokeDasharray="5 4" />
      <path d="M47 104v38m-9 -27 9 -11 9 11" strokeWidth="2" />
      <rect x="12" y="9" width="70" height="80" rx="3" fill="currentColor" fillOpacity=".08"/>
      {Array.from({length:9}, (_,i) => <path key={i} d={`M18 ${16 + i*8}h58`} />)}
      <path d="M13 9V3h68v6M12 82h70M47 82v7" />
    </g>)}
  </g>
}

function Switchgear() {
  return <g>
    {[32, 285].map(x => <g key={x} transform={`translate(${x} 54)`}>
      {[0,1,2].map(i => <g key={i} transform={`translate(0 ${i * 56})`}>
        <rect width="102" height="51" rx="3" fill="currentColor" fillOpacity=".09"/>
        <rect x="5" y="5" width="92" height="41" rx="2"/>
        <path d="M15 25l12 -16 12 16ZM27 14v6M15 32h24m-24 5h24"/>
        {Array.from({length:7}, (_,j) => <path key={j} d={`M53 ${10+j*5}h36`}/>)}
      </g>)}
    </g>)}
    <path d="M134 114h150m-150 5h150m-150 5h150m-150 5h150M207 114V55h78M211 114V59h74"/>
    <rect x="188" y="97" width="48" height="48" rx="6" fill="#171a24"/>
    <path d="M215 104l-14 20h10l-2 13 14-20h-10Z" strokeWidth="2"/>
  </g>
}

export function Blueprint({ type }: { type: Zone['zoneType'] }) {
  return <svg aria-hidden="true" className="blueprint" viewBox="0 0 420 240" preserveAspectRatio="none"
    fill="none" stroke="currentColor" strokeWidth="1.25">
    {type === 'LOADING_DOCK' ? <Dock/> : type === 'POWER_ROOM' ? <Switchgear/> :
      <>
        {[26, 279].map(x => <g key={x}>{[58,98,169,209].map(y => <Rack x={x} y={y-10} key={y}/>)}</g>)}
        <Fan x={177}/><Fan x={243}/>
        <path d="M177 112V48h66v64m-60 0V54h54v58M177 168v52h66v-52" strokeDasharray="4 4"/>
      </>}
  </svg>
}
