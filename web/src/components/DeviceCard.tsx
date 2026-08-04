import { Pencil } from 'lucide-react'

import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DeviceAvatar } from '@/components/DeviceIcon'
import { formatBytes, formatDuration, formatRate } from '@/lib/format'
import type { ClientInfo } from '@/lib/api'

interface Props {
  client: ClientInfo
  onEdit: (client: ClientInfo) => void
}

/**
 * 单台设备卡片。
 *
 * 流量和网速都只给合计值，不拆上下行——用的人只关心「这台机器吃了多少」。
 */
export function DeviceCard({ client, onEdit }: Props) {
  const traffic = client.rxBytes + client.txBytes
  const rate = client.rxRate + client.txRate

  return (
    <div className="rounded-2xl border bg-card p-4">
      <div className="flex items-start gap-3">
        <DeviceAvatar kind={client.kind} />

        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2">
            <span className="truncate text-sm font-medium">{client.name ?? '未知设备'}</span>
            <span className="size-[6px] shrink-0 rounded-full bg-success" />
          </div>

          <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
            <span>{client.kindLabel}</span>
            {client.model && (
              <>
                <span className="opacity-40">·</span>
                <span className="font-mono">{client.model}</span>
              </>
            )}
            <span className="opacity-40">·</span>
            <span className="font-mono tabular">{client.ip}</span>
          </div>

          {(client.tags.length > 0 || client.group) && (
            <div className="mt-2 flex flex-wrap gap-1.5">
              {client.group && <Badge variant="outline">{client.group}</Badge>}
              {client.tags.map((tag) => (
                <Badge key={tag}>{tag}</Badge>
              ))}
            </div>
          )}
        </div>

        <Button
          variant="ghost"
          size="icon"
          onClick={() => onEdit(client)}
          aria-label="编辑设备"
          title="重命名 / 标签 / 分组"
        >
          <Pencil className="size-4" />
        </Button>
      </div>

      <div className="mt-3 grid grid-cols-3 gap-3 border-t pt-3">
        <Stat label="流量消耗" value={client.trafficAvailable ? formatBytes(traffic) : '暂不可用'} />
        <Stat label="实时网速" value={client.trafficAvailable ? formatRate(rate) : '暂不可用'} />
        <Stat label="已连接" value={formatDuration(client.connectedMillis)} />
      </div>
    </div>
  )
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className="mt-0.5 text-sm font-medium tabular">{value}</p>
    </div>
  )
}
