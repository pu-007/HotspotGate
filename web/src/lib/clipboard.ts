/**
 * 复制文本。
 *
 * 后台是 http://gate.lan:8080 这种非安全上下文，navigator.clipboard 根本不存在，
 * 所以必须有 execCommand 兜底。兜底用的 textarea 要塞进当前弹窗里：
 * Radix 的焦点陷阱会把移到弹窗外的焦点立刻抢回去，选区一丢就复制了个空。
 */
export async function copyText(text: string): Promise<boolean> {
  try {
    if (window.isSecureContext && navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // 权限被拒之类，走兜底
  }

  const host =
    (document.activeElement?.closest('[role="dialog"]') as HTMLElement | null) ?? document.body
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.top = '0'
  textarea.style.left = '0'
  textarea.style.opacity = '0'
  textarea.style.pointerEvents = 'none'
  host.appendChild(textarea)
  const previous = document.activeElement as HTMLElement | null
  textarea.focus({ preventScroll: true })
  textarea.select()
  textarea.setSelectionRange(0, text.length)
  let ok = false
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  }
  host.removeChild(textarea)
  previous?.focus?.({ preventScroll: true })
  return ok
}
