export type TransportMode = 'wifi_direct' | 'ethernet' | 'usb_aoa'
export type DeviceRole = 'controller' | 'display'
export type ImageId = 'A' | 'B' | 'C'

export type UnifiedTransportState =
  | 'idle'
  | 'detecting'
  | 'permission_required'
  | 'connecting'
  | 'handshaking'
  | 'connected'
  | 'reconnecting'
  | 'disconnected'
  | 'unsupported'
  | 'error'

export interface SupportInfo {
  wifiDirectSupported: boolean
  ethernetAvailable: boolean
  ethernetIpv4: string | null
  ethernetInterface: string | null
  usbHostSupported: boolean
  usbAccessorySupported: boolean
  usbDeviceCount: number
  usbAccessoryCount: number
}

export interface TransportOptions {
  mode: TransportMode
  role: DeviceRole
  deviceName: string
  protocolVersion?: number
  listenPort?: number
}

export type ConnectionTarget =
  | { type: 'wifi_direct'; deviceAddress: string }
  | { type: 'ethernet'; host: string; port: number }
  | { type: 'usb_host'; deviceName: string }
  | { type: 'usb_accessory'; key: string }

export type TransportEvent =
  | { type: 'state_changed'; state: UnifiedTransportState; error?: string | null }
  | { type: 'line_received'; rawLine: string }
  | { type: 'ethernet_peers'; peers: Array<{ displayName: string; hostIp: string; port: number; role?: string }> }
  | { type: 'usb_probe_updated'; deviceCount: number; accessoryCount: number; stage: string }
  | { type: 'error'; code: string; message: string }
  | { type: 'log'; timestampMs: number; category: string; message: string }

export interface Transport {
  checkSupport(): Promise<SupportInfo>
  start(options: TransportOptions): Promise<void>
  connect(target: ConnectionTarget): Promise<void>
  sendMessage(message: string): Promise<void>
  disconnect(): Promise<void>
  getState(): UnifiedTransportState
  onEvent(callback: (event: TransportEvent) => void): () => void
  dispose(): void
}
