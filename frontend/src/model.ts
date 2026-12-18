import { Bolt, DoorClosed, Droplets, Fan, Snowflake, Thermometer, Truck, Wind, Zap, WifiOff, DoorOpen, ThermometerSun } from 'lucide-react'
import type { Sensor, Reading } from './telemetry'

export const zoneIcons = { FREEZER: Snowflake, CHILLER: Wind, LOADING_DOCK: Truck, POWER_ROOM: Bolt }
export const instruments = {
  TEMP: [Thermometer, 'Temperature'], HUMIDITY: [Droplets, 'Humidity'], POWER: [Zap, 'Power draw'],
  COMPRESSOR: [Fan, 'Compressor'], DOOR: [DoorClosed, 'Door state'],
} as const
export const faults = {
  COOLING_FAILURE: [ThermometerSun, 'Cooling failure', 'Stop cooling and warm adjacent zones.'],
  DOOR_STUCK_OPEN: [DoorOpen, 'Door stuck open', 'Raise temperature, humidity and compressor load.'],
  POWER_SPIKE: [Zap, 'Power spike', 'Push power draw above the critical threshold.'],
  PACKET_DROP: [WifiOff, 'Packet drop', 'Interrupt telemetry and take sensors offline.'],
} as const

export function format(sensor: Sensor, sample?: Reading) {
  const v = sample?.value
  if (v == null) return sample?.dropped ? 'No data' : '—'
  switch (sensor.sensorType) {
    case 'DOOR': return v ? 'Open' : 'Closed'
    case 'POWER': return (v / 1000).toFixed(2) + ' kW'
    case 'TEMP': return v.toFixed(1) + '°C'
    case 'HUMIDITY': return Math.round(v) + '%'
    case 'COMPRESSOR': return Math.round(v) + ' RPM'
  }
}
