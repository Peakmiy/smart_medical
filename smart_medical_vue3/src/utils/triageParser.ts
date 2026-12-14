export interface HospitalDept {
  id: number | string
  name: string
  description?: string
}

export interface ParsedDeptItem {
  role: 'primary' | 'secondary'
  label: string
  rawName: string
  note: string
  matchedDept: HospitalDept | null
}

export interface ParsedTriage {
  hasStructure: boolean
  analysis: string
  departmentItems: ParsedDeptItem[]
  departmentRaw: string
  reason: string
  treatment: string
  warning: string
  tips: string
  rest: string
}

type SectionKey = 'analysis' | 'department' | 'reason' | 'treatment' | 'warning' | 'tips'

const SECTION_KEYWORDS =
  '症状组合分析|症状分析|病情分析|推荐就诊科室|推荐科室|建议就诊科室|推荐理由|推荐原因|治疗方案|治疗建议|规范治疗|注意事项|重要提醒|生活调理|生活建议|日常护理'

const MARKDOWN_HEADING_RE = new RegExp(
  `^\\s*#{1,6}\\s*(?:[🏥💬✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]\\s*)?(?:\\d+\\s*[.、．)]\\s*)?(?:\\*\\*)?(${SECTION_KEYWORDS})(?:\\*\\*)?\\s*[:：]?\\s*(.*)$`
)

const INLINE_MD_HEADING_RE = new RegExp(
  `([^\\n#])\\s*(#{1,6}\\s*(?:[🏥💬✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]\\s*)?(?:\\d+\\s*[.、．)]\\s*)?(?:\\*\\*)?(?:${SECTION_KEYWORDS})(?:\\*\\*)?\\s*[:：]?)`,
  'g'
)

const LEGACY_MARKER_RE = new RegExp(
  `(?:^|[\\n\\r\\s。！？!?;；])(?:\\d+\\s*[.、．)]\\s*)?(?:[🏥💬✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]\\s*)?(?:\\*\\*)?(${SECTION_KEYWORDS})(?:\\*\\*)?\\s*[:：]`,
  'g'
)

const INCOMPLETE_HEADING_TAIL_RE = /\n\s*#{1,6}\s*[^\n]{0,16}$/

function mapKeywordToSection(keyword: string): SectionKey {
  if (/症状|病情/.test(keyword)) return 'analysis'
  if (/科室/.test(keyword)) return 'department'
  if (/理由|原因/.test(keyword)) return 'reason'
  if (/治疗/.test(keyword)) return 'treatment'
  if (/注意|提醒/.test(keyword)) return 'warning'
  return 'tips'
}

/**
 * 解析单行 SSE `data:` 帧。
 * 支持新格式 `data: {"delta": "..."}`（完整保留换行和空格），并向下兼容旧纯文本帧。
 */
export function decodeSseDataLine(line: string): { done: boolean; delta: string } {
  const raw = line.startsWith('data: ') ? line.slice(6) : line.slice(5)
  const trimmed = raw.trim()
  if (trimmed === '[COMPLETE]') {
    return { done: true, delta: '' }
  }
  if (trimmed.startsWith('{') && trimmed.endsWith('}')) {
    try {
      const obj = JSON.parse(trimmed)
      if (obj && typeof obj.delta === 'string') {
        return { done: false, delta: obj.delta }
      }
    } catch {
      // 非 JSON 帧，按纯文本兼容
    }
  }
  return { done: false, delta: raw }
}

/**
 * 匹配本院真实科室：精确匹配优先，其次按科室名长度降序做包含匹配（避免“神经内科”误命中“内科”）。
 */
export function matchHospitalDept(
  name: string,
  hospitalDepts: HospitalDept[]
): HospitalDept | null {
  const target = cleanDeptToken(name)
  if (!target || !hospitalDepts.length) return null

  const exact = hospitalDepts.find((d) => d.name?.trim() === target)
  if (exact) return exact

  const sorted = [...hospitalDepts]
    .filter((d) => d.name && d.name.trim().length >= 2)
    .sort((a, b) => b.name.trim().length - a.name.trim().length)

  for (const d of sorted) {
    const deptName = d.name.trim()
    if (target.includes(deptName)) return d
  }
  if (target.length >= 2) {
    for (const d of sorted) {
      const deptName = d.name.trim()
      if (deptName.includes(target)) return d
    }
  }
  return null
}

function cleanDeptToken(text: string): string {
  return text
    .replace(/\*\*/g, '')
    .replace(/[🏥✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]/g, '')
    .replace(/^[：:\s\-*•]+|[：:\s。；;,，]+$/g, '')
    .trim()
}

function splitNameAndNote(rawValue: string): { rawName: string; note: string } {
  const cleaned = rawValue
    .replace(/\*\*/g, '')
    .replace(/[🏥✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]/g, '')
    .trim()

  const parenMatch = cleaned.match(/^([^（(]+?)\s*[（(]([^）)]+)[）)]\s*(.*)$/)
  if (parenMatch) {
    const rawName = cleanDeptToken(parenMatch[1])
    const extra = [parenMatch[2].trim(), parenMatch[3].trim()].filter(Boolean).join(' ')
    return { rawName, note: extra }
  }
  return { rawName: cleanDeptToken(cleaned), note: '' }
}

function isNoneDept(name: string): boolean {
  return /^(无|暂无|无次选|无须|无需|不适用|none)$/i.test(name.trim())
}

function extractDepartmentSection(
  sectionText: string,
  hospitalDepts: HospitalDept[]
): { items: ParsedDeptItem[]; rawHtml: string } {
  const rawNormalized = sectionText.replace(/\r\n/g, '\n').trim()
  const normalized = rawNormalized.replace(/\*\*/g, '').trim()

  if (!normalized) {
    return { items: [], rawHtml: '' }
  }

  // 检测是否属于旧格式“分情况多组首选”（如“头晕：首选... 头痛：首选...”）
  const primaryMatches = normalized.match(/首选(?:科室)?\s*[:：]?/g) || []
  if (primaryMatches.length > 1) {
    const matchedList = extractAllMatchedDepts(normalized, hospitalDepts)
    const items: ParsedDeptItem[] = matchedList.map((dept, idx) => ({
      role: idx === 0 ? 'primary' : 'secondary',
      label: idx === 0 ? '匹配院内科室' : '相关院内科室',
      rawName: dept.name,
      note: '',
      matchedDept: dept
    }))
    return { items, rawHtml: renderMarkdown(rawNormalized) }
  }

  // 将可能写在同一行的“首选... 次选...”拆行
  const lines = normalized
    .replace(/[;；]\s*(?=次选(?:科室)?)/g, '\n')
    .replace(/\s+(?=次选(?:科室)?\s*[:：])/g, '\n')
    .split('\n')
    .map((l) => l.replace(/^\s*(?:[-*•+]|\d+[.、．)])\s*/, '').trim())
    .filter(Boolean)

  const items: ParsedDeptItem[] = []
  const leftoverLines: string[] = []

  for (const line of lines) {
    const primaryLine = line.match(/^首选(?:就诊)?(?:科室)?\s*[:：]\s*(.+)$/)
    const secondaryLine = line.match(/^次选(?:就诊)?(?:科室)?\s*[:：]\s*(.+)$/)

    if (primaryLine) {
      const { rawName, note } = splitNameAndNote(primaryLine[1])
      if (rawName && !isNoneDept(rawName)) {
        items.push({
          role: 'primary',
          label: '首选科室',
          rawName,
          note,
          matchedDept: matchHospitalDept(rawName, hospitalDepts)
        })
      } else if (note) {
        leftoverLines.push(note)
      }
    } else if (secondaryLine) {
      const { rawName, note } = splitNameAndNote(secondaryLine[1])
      if (rawName && !isNoneDept(rawName)) {
        items.push({
          role: 'secondary',
          label: '次选科室',
          rawName,
          note,
          matchedDept: matchHospitalDept(rawName, hospitalDepts)
        })
      } else if (note) {
        items.push({
          role: 'secondary',
          label: '补充建议',
          rawName: '',
          note,
          matchedDept: null
        })
      }
    } else {
      leftoverLines.push(line)
    }
  }

  // 若整段没有“首选/次选”标签，尝试将首行短文本识别为首选科室
  if (!items.length && lines.length > 0) {
    const first = lines[0]
    const { rawName, note } = splitNameAndNote(first)
    if (rawName && rawName.length <= 16) {
      items.push({
        role: 'primary',
        label: '首选科室',
        rawName,
        note,
        matchedDept: matchHospitalDept(rawName, hospitalDepts)
      })
      const rest = lines.slice(1).join('\n').trim()
      return { items, rawHtml: rest ? renderMarkdown(rest) : '' }
    }
    return { items: [], rawHtml: renderMarkdown(normalized) }
  }

  return {
    items,
    rawHtml: leftoverLines.length ? renderMarkdown(leftoverLines.join('\n')) : ''
  }
}

function extractAllMatchedDepts(
  text: string,
  hospitalDepts: HospitalDept[]
): HospitalDept[] {
  if (!hospitalDepts.length) return []
  const sorted = [...hospitalDepts]
    .filter((d) => d.name && d.name.trim().length >= 2)
    .sort((a, b) => b.name.trim().length - a.name.trim().length)

  const found: HospitalDept[] = []
  let remaining = text
  for (const d of sorted) {
    const name = d.name.trim()
    if (remaining.includes(name)) {
      found.push(d)
      remaining = remaining.split(name).join(' ')
    }
  }
  return found
}

function stripTrailingOrphanNumber(text: string): string {
  return text.replace(/(?:\s|^)\d+\s*[.、．)]\s*$/, '').trim()
}

function stripLeadingOrphanNumber(text: string): string {
  return text.replace(/^\s*\d+\s*[.、．)]\s*\n?/, '').trim()
}

function normalizeInlineHeadings(raw: string): string {
  return raw.replace(INLINE_MD_HEADING_RE, '$1\n$2')
}

/**
 * 还原被旧版后端压成单行的 `-中文` / `-**加粗**` 列表项，同时保护 `1-2天`、`CT-平扫` 等连字符。
 */
function restoreSquashedBullets(text: string): string {
  let out = text.replace(/^\s*-(?=[\u4e00-\u9fa5*])/gm, '- ')
  out = out.replace(/([。！？；：.!?;:\s])-(?=[\u4e00-\u9fa5*])/g, '$1\n- ')
  if (!out.includes('\n')) {
    out = out.replace(/([。！？；：.!?;:])\s*-\s+(?=[\u4e00-\u9fa5*])/g, '$1\n- ')
  }
  return out.replace(/\n{3,}/g, '\n\n').trim()
}

function parseByMarkdownHeadings(raw: string): {
  matched: boolean
  sections: Partial<Record<SectionKey, string>>
  rest: string
} {
  const lines = normalizeInlineHeadings(raw).split('\n')
  const sections: Partial<Record<SectionKey, string>> = {}
  const restParts: string[] = []

  let currentKey: SectionKey | null = null
  let buffer: string[] = []
  let matchedCount = 0

  const flush = () => {
    const text = buffer.join('\n').trim()
    buffer = []
    if (!text) return
    if (currentKey) {
      sections[currentKey] = sections[currentKey]
        ? `${sections[currentKey]}\n\n${text}`
        : text
    } else {
      restParts.push(text)
    }
  }

  for (const line of lines) {
    const m = line.match(MARKDOWN_HEADING_RE)
    if (m) {
      flush()
      currentKey = mapKeywordToSection(m[1])
      matchedCount += 1
      const inlineBody = (m[2] || '').trim()
      if (inlineBody) buffer.push(inlineBody)
    } else {
      buffer.push(line)
    }
  }
  flush()

  return {
    matched: matchedCount > 0,
    sections,
    rest: restParts.join('\n\n').trim()
  }
}

/**
 * 旧数据兼容模式：修复历史上被压成单行的 `1. 症状分析：... 2. 推荐科室：... 3. 推荐理由：... 4. 注意事项：...`
 */
function parseLegacyFormat(raw: string): {
  matched: boolean
  sections: Partial<Record<SectionKey, string>>
  rest: string
} {
  const cleaned = raw.replace(/\*\*/g, '')
  LEGACY_MARKER_RE.lastIndex = 0

  interface MarkerHit {
    key: SectionKey
    delimiterStart: number
    bodyStart: number
  }

  const hits: MarkerHit[] = []
  let m: RegExpExecArray | null
  while ((m = LEGACY_MARKER_RE.exec(cleaned)) !== null) {
    const fullMatch = m[0]
    const keyword = m[1]
    // 保留前置标点（如句号），仅从编号/空白开始切分
    const firstChar = fullMatch[0]
    const keepPrefix = /[。！？!?;；]/.test(firstChar) ? 1 : 0
    hits.push({
      key: mapKeywordToSection(keyword),
      delimiterStart: m.index + keepPrefix,
      bodyStart: m.index + fullMatch.length
    })
  }

  // 至少命中 2 个导诊板块（或包含推荐科室）才认定为旧版导诊结构，避免普通闲聊误判
  const uniqueKeys = new Set(hits.map((h) => h.key))
  if (uniqueKeys.size < 2 && !uniqueKeys.has('department')) {
    return { matched: false, sections: {}, rest: '' }
  }

  const sections: Partial<Record<SectionKey, string>> = {}
  const preamble = stripTrailingOrphanNumber(
    stripLeadingOrphanNumber(cleaned.slice(0, hits[0].delimiterStart))
  )

  for (let i = 0; i < hits.length; i++) {
    const cur = hits[i]
    const nextStart = i + 1 < hits.length ? hits[i + 1].delimiterStart : cleaned.length
    const body = stripTrailingOrphanNumber(cleaned.slice(cur.bodyStart, nextStart).trim())
    if (!body) continue
    sections[cur.key] = sections[cur.key] ? `${sections[cur.key]}\n\n${body}` : body
  }

  return {
    matched: true,
    sections,
    rest: preamble
  }
}

export function parseTriage(
  raw: string,
  hospitalDepts: HospitalDept[] = [],
  isStreaming = false
): ParsedTriage {
  const empty: ParsedTriage = {
    hasStructure: false,
    analysis: '',
    departmentItems: [],
    departmentRaw: '',
    reason: '',
    treatment: '',
    warning: '',
    tips: '',
    rest: ''
  }
  if (!raw || !raw.trim()) return empty

  let normalized = raw.replace(/\r\n/g, '\n')

  // 流式输出时忽略末尾尚未输完的 `#` 标题行，防止卡片瞬时闪烁
  if (isStreaming) {
    if (/^\s*#{1,6}\s*[^\n]{0,16}$/.test(normalized)) {
      return empty
    }
    normalized = normalized.replace(INCOMPLETE_HEADING_TAIL_RE, '')
  }

  let parsed = parseByMarkdownHeadings(normalized)
  if (!parsed.matched) {
    parsed = parseLegacyFormat(normalized)
  }

  if (!parsed.matched) {
    return empty
  }

  const result: ParsedTriage = {
    ...empty,
    hasStructure: true
  }

  if (parsed.sections.analysis) {
    result.analysis = renderMarkdown(restoreSquashedBullets(parsed.sections.analysis))
  }
  if (parsed.sections.department) {
    const dept = extractDepartmentSection(
      restoreSquashedBullets(parsed.sections.department),
      hospitalDepts
    )
    result.departmentItems = dept.items
    result.departmentRaw = dept.rawHtml
  }
  if (parsed.sections.reason) {
    result.reason = renderMarkdown(restoreSquashedBullets(parsed.sections.reason))
  }
  if (parsed.sections.treatment) {
    result.treatment = renderMarkdown(restoreSquashedBullets(parsed.sections.treatment))
  }
  if (parsed.sections.warning) {
    result.warning = renderMarkdown(restoreSquashedBullets(parsed.sections.warning))
  }
  if (parsed.sections.tips) {
    result.tips = renderMarkdown(restoreSquashedBullets(parsed.sections.tips))
  }
  if (parsed.rest) {
    result.rest = renderMarkdown(restoreSquashedBullets(parsed.rest))
  }

  return result
}

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function formatInlineMarkdown(escapedLine: string): string {
  return escapedLine
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/`([^`]+)`/g, '<code>$1</code>')
}

function splitTableCells(line: string): string[] {
  let trimmed = line.trim()
  if (trimmed.startsWith('|')) trimmed = trimmed.slice(1)
  if (trimmed.endsWith('|')) trimmed = trimmed.slice(0, -1)
  const cells: string[] = []
  let current = ''
  for (let i = 0; i < trimmed.length; i++) {
    if (trimmed[i] === '\\' && trimmed[i + 1] === '|') {
      current += '|'
      i++
    } else if (trimmed[i] === '|') {
      cells.push(current.trim())
      current = ''
    } else {
      current += trimmed[i]
    }
  }
  cells.push(current.trim())
  return cells
}

function parseTableAlignments(line: string): Array<'left' | 'center' | 'right'> | null {
  if (!line.includes('|')) return null
  const cells = splitTableCells(line)
  if (cells.length < 2) return null
  const aligns: Array<'left' | 'center' | 'right'> = []
  for (const cell of cells) {
    if (!/^:?-{3,}:?$/.test(cell)) return null
    const left = cell.startsWith(':')
    const right = cell.endsWith(':')
    if (left && right) aligns.push('center')
    else if (right) aligns.push('right')
    else aligns.push('left')
  }
  return aligns
}

function isTableRowCandidate(line: string): boolean {
  return line.includes('|') && splitTableCells(line).length >= 2
}

/**
 * 安全 Markdown 渲染：支持加粗、行内代码、无序/有序列表、子标题、表格与段落。
 */
export function renderMarkdown(text: string): string {
  if (!text || !text.trim()) return ''

  const lines = escapeHtml(text.replace(/\r\n/g, '\n').trim()).split('\n')
  const blocks: string[] = []
  let listType: 'ul' | 'ol' | null = null
  let listItems: string[] = []
  let paraLines: string[] = []

  const flushParagraph = () => {
    if (!paraLines.length) return
    blocks.push(`<p>${paraLines.map(formatInlineMarkdown).join('<br>')}</p>`)
    paraLines = []
  }

  const flushList = () => {
    if (!listType || !listItems.length) {
      listType = null
      listItems = []
      return
    }
    blocks.push(
      `<${listType}>${listItems.map((item) => `<li>${formatInlineMarkdown(item)}</li>`).join('')}</${listType}>`
    )
    listType = null
    listItems = []
  }

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim()
    if (!line) {
      flushParagraph()
      flushList()
      continue
    }

    const nextLine = i + 1 < lines.length ? lines[i + 1].trim() : ''
    const alignments = isTableRowCandidate(line) ? parseTableAlignments(nextLine) : null
    if (alignments) {
      flushParagraph()
      flushList()
      const headerCells = splitTableCells(line)
      const colCount = Math.max(headerCells.length, alignments.length)
      const alignAttr = (idx: number) => {
        const align = alignments[idx] || 'left'
        return align === 'left' ? '' : ` style="text-align:${align}"`
      }

      const theadCells = Array.from({ length: colCount }, (_, idx) => {
        const content = formatInlineMarkdown(headerCells[idx] ?? '')
        return `<th${alignAttr(idx)}>${content}</th>`
      }).join('')

      const bodyRows: string[] = []
      i += 2
      while (i < lines.length) {
        const rowLine = lines[i].trim()
        if (!rowLine || !rowLine.includes('|')) {
          i -= 1
          break
        }
        const rawCells = splitTableCells(rowLine)
        const tds = Array.from({ length: colCount }, (_, idx) => {
          const content = formatInlineMarkdown(rawCells[idx] ?? '')
          return `<td${alignAttr(idx)}>${content}</td>`
        }).join('')
        bodyRows.push(`<tr>${tds}</tr>`)
        i += 1
      }

      const tbody = bodyRows.length ? `<tbody>${bodyRows.join('')}</tbody>` : ''
      blocks.push(
        `<div class="md-table-wrap"><table><thead><tr>${theadCells}</tr></thead>${tbody}</table></div>`
      )
      continue
    }

    const headingMatch = line.match(/^#{1,6}\s+(.+)$/)
    if (headingMatch) {
      flushParagraph()
      flushList()
      blocks.push(`<h4>${formatInlineMarkdown(headingMatch[1].trim())}</h4>`)
      continue
    }

    const ulMatch = line.match(/^(?:[-*•+])\s+(.+)$/)
    if (ulMatch) {
      flushParagraph()
      if (listType && listType !== 'ul') flushList()
      listType = 'ul'
      listItems.push(ulMatch[1].trim())
      continue
    }

    const olMatch = line.match(/^\d+[.、．)]\s+(.+)$/)
    if (olMatch) {
      flushParagraph()
      if (listType && listType !== 'ol') flushList()
      listType = 'ol'
      listItems.push(olMatch[1].trim())
      continue
    }

    flushList()
    paraLines.push(line)
  }

  flushParagraph()
  flushList()
  return blocks.join('')
}
