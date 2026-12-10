import { Client } from '@stomp/stompjs'
import { WS_BASE_URL } from '@/api'
import { getRoleByPath, getAuthByPath } from '@/utils/auth'

export function createWsClient(consultationId: number, onMessage: (msg: any) => void) {
  const role = getRoleByPath(location.pathname)
  const { token } = getAuthByPath(location.pathname)
  const client = new Client({
    brokerURL: `${WS_BASE_URL}/ws/consultation/${consultationId}?token=${token}`,
    onConnect: () => {},
    onStompError: frame => console.error('STOMP error:', frame.headers['message']),
  })
  client.onConnect = () => {
    client.subscribe(`/topic/consultation/${consultationId}`, msg => {
      onMessage(JSON.parse(msg.body))
    })
  }
  client.activate()
  return client
}
