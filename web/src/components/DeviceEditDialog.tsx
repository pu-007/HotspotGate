import { useEffect, useState } from 'react'
import { Loader2, X } from 'lucide-react'

import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { renameDevice, setDeviceGroup, setDeviceTags, type ClientInfo } from '@/lib/api'

interface Props {
  client: ClientInfo | null
  onClose: () => void
  onSaved: () => void
}

/** 设备的重命名、标签和分组编辑。 */
export function DeviceEditDialog({ client, onClose, onSaved }: Props) {
  const [nickname, setNickname] = useState('')
  const [group, setGroup] = useState('')
  const [tags, setTags] = useState<string[]>([])
  const [tagDraft, setTagDraft] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!client) return
    // 探测出来的名字只当占位符，别塞进输入框——否则用户一保存就把它变成了手动昵称
    setNickname('')
    setGroup(client.group ?? '')
    setTags(client.tags)
    setTagDraft('')
    setError(null)
  }, [client])

  const addTag = () => {
    const value = tagDraft.trim()
    if (!value || tags.includes(value) || tags.length >= 8) return
    setTags([...tags, value])
    setTagDraft('')
  }

  const save = async () => {
    if (!client?.mac) return
    setSaving(true)
    setError(null)
    try {
      await Promise.all([
        renameDevice(client.mac, nickname.trim() || null),
        setDeviceTags(client.mac, tags),
        setDeviceGroup(client.mac, group.trim() || null),
      ])
      onSaved()
      onClose()
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={Boolean(client)} onOpenChange={(open) => !open && !saving && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>编辑设备</DialogTitle>
          <DialogDescription>
            {client?.name ?? ''}
            {client?.mac && <span className="ml-1 font-mono text-xs">{client.mac}</span>}
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4 py-2">
          <div className="space-y-1.5">
            <Label htmlFor="nickname">名称</Label>
            <Input
              id="nickname"
              value={nickname}
              onChange={(event) => setNickname(event.target.value)}
              placeholder={client?.name ?? '给这台设备起个名字'}
              maxLength={30}
            />
            <p className="text-xs text-muted-foreground">留空则继续用自动识别出来的名字</p>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="group">分组</Label>
            <Input
              id="group"
              value={group}
              onChange={(event) => setGroup(event.target.value)}
              placeholder="例如：家人、办公、访客"
              maxLength={20}
            />
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="tag">标签</Label>
            <div className="flex gap-2">
              <Input
                id="tag"
                value={tagDraft}
                onChange={(event) => setTagDraft(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault()
                    addTag()
                  }
                }}
                placeholder="回车添加"
                maxLength={12}
              />
              <Button variant="outline" onClick={addTag} disabled={!tagDraft.trim()}>
                添加
              </Button>
            </div>
            {tags.length > 0 && (
              <div className="flex flex-wrap gap-1.5 pt-1">
                {tags.map((tag) => (
                  <Badge key={tag} className="gap-1 pr-1.5">
                    {tag}
                    <button
                      type="button"
                      onClick={() => setTags(tags.filter((item) => item !== tag))}
                      className="rounded-full opacity-60 transition-opacity hover:opacity-100"
                      aria-label={`移除 ${tag}`}
                    >
                      <X className="size-3" />
                    </button>
                  </Badge>
                ))}
              </div>
            )}
          </div>

          {error && <p className="text-xs text-destructive">{error}</p>}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button onClick={save} disabled={saving}>
            {saving && <Loader2 className="size-4 animate-spin" />}
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
