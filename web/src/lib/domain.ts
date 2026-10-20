/**
 * 固定域名校验。和后端口径一致：至少两段、每段只能是字母数字和连字符、不能以 .local 结尾。
 * 额外按 DNS 惯例拦住「段首段尾是连字符」和超长，这两种后端也解析不了。
 * 返回 null 表示合法，否则返回一句能直接给人看的话。
 */
export function validateDomain(raw: string): string | null {
  const domain = normalizeDomain(raw)
  if (!domain) return '填一个域名，比如 gate.lan'
  if (domain.length > 253) return '域名太长了'

  const labels = domain.split('.')
  if (labels.length < 2) return '至少要两段，比如 gate.lan'
  for (const label of labels) {
    if (!label) return '两个点之间不能是空的'
    if (!/^[a-z0-9-]+$/.test(label)) return '只能用字母、数字和连字符'
    if (label.startsWith('-') || label.endsWith('-')) return '每一段不能以连字符开头或结尾'
    if (label.length > 63) return '每一段最多 63 个字符'
  }
  if (domain.endsWith('.local')) return '.local 留给 mDNS 用了，换个后缀，比如 .lan'
  return null
}

/** 去空格、转小写、去掉末尾的点。 */
export function normalizeDomain(raw: string): string {
  return raw.trim().toLowerCase().replace(/\.$/, '')
}
