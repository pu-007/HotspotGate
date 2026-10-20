import { clsx, type ClassValue } from 'clsx'
import { extendTailwindMerge } from 'tailwind-merge'

/**
 * 让 tailwind-merge 认识我们自定义的 token。
 *
 * 不告诉它的话，`text-h3`（字号）和 `text-text-2`（颜色）都以 text- 开头，
 * 会被当成同一组互相覆盖——写在后面的那个把前面的吃掉，字号或颜色就悄悄丢了。
 */
const twMerge = extendTailwindMerge({
  extend: {
    theme: {
      text: ['display', 'h1', 'h2', 'h3', 'body', 'callout', 'caption', 'micro', 'metric'],
      radius: ['hero', 'card', 'banner', 'block', 'control', 'icon'],
      shadow: ['card', 'hero', 'overlay', 'thumb'],
    },
  },
})

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}

export const clamp = (value: number, min: number, max: number) =>
  Math.min(max, Math.max(min, value))

export const prefersReducedMotion = () =>
  typeof window !== 'undefined' &&
  window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
