import { useEffect, useSyncExternalStore } from 'react'

/**
 * 「有弹窗开着」的全局计数。
 *
 * useGateStream 的老规矩：弹窗打开期间照收帧、但不刷界面——
 * 省下重渲染让开合动画跑顺，用户正在填表时脚下的数字也别乱跳。
 * 每个 Dialog 打开时登记一下，GateProvider 据此暂停刷新。
 * （设备详情 Sheet 不登记：它本身就要显示实时速率。）
 */
let count = 0
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((listener) => listener())

export function useOverlayLock(active: boolean) {
  useEffect(() => {
    if (!active) return
    count += 1
    emit()
    return () => {
      count -= 1
      emit()
    }
  }, [active])
}

export function useOverlayPaused(): boolean {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => count > 0,
    () => false,
  )
}
