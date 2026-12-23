import { createRequire } from 'node:module'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'

const require = createRequire(import.meta.url)
const sharp = require(process.env.UML_SHARP_MODULE || 'sharp')
export const strategies = ['Structured', 'DDD', 'FullPower']
export function features(strategy) {
  const full = strategy === 'FullPower'
  return { full, domain: full || strategy === 'DDD' }
}
export const javaName = name => name === 'DDD' ? 'Ddd' : name
export const source = pkg => readFileSync(resolve('backend/src/main/java/com/municipal/rbaccore',
  pkg.replaceAll('.', '/') + '.java'), 'utf8')

const ink = '#152033'
const line = '#566070'
const escape = value => value.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
export const measure = s => [...s].reduce((w, ch) => w + (ch.charCodeAt(0) > 255 ? 1 : 0.57), 0)

export function text(x, y, s, size = 17, align = 'start', color = ink, weight = 400, limit = Infinity) {
  const fontSize = Math.min(size, limit / measure(s))
  if (fontSize < 13) throw Error('放宽画布或缩短签名 ' + s)
  return `<text x="${x}" y="${y}" font-size="${fontSize}" font-weight="${weight}" text-anchor="${align}" fill="${color}">${escape(s)}</text>`
}

export function rect(x, y, w, h, fill = 'white', stroke = line, r = 0) {
  return `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" stroke="${stroke}" stroke-width="1.5"/>`
}

export function path(points, end = '', dashed = false, color = line) {
  return `<polyline points="${points.join(' ')}" fill="none" stroke="${color}" stroke-width="1.8"` +
    (dashed ? ' stroke-dasharray="8 6"' : '') + (end ? ' marker-end="url(#' + end + ')"' : '') + '/>'
}

const markers = Object.entries({ open: line, triangle: line, filled: line, exception: '#c12a35' })
  .map(([id, color]) => {
    const closed = id === 'triangle' || id === 'filled'
    const fill = id === 'triangle' ? 'white' : closed ? color : 'none'
    return `<marker id="${id}" markerUnits="userSpaceOnUse" markerWidth="18" markerHeight="18" refX="16" refY="9" orient="auto"><path d="M1 2L16 9L1 16${closed ? 'Z' : ''}" stroke="${color}" stroke-width="1.8" fill="${fill}"/></marker>`
  }).join('')

export async function save(id, width, height, title, subtitle, body) {
  const directory = process.env.UML_OUTPUT_DIR || 'docs/design'
  mkdirSync(directory, { recursive: true })
  const file = resolve(directory, id)
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">
<title>${escape(title)}</title><desc>${escape(subtitle)}</desc><defs>${markers}</defs>
<rect width="100%" height="100%" fill="white"/>
<g font-family="Segoe UI,Microsoft YaHei,sans-serif">
${text(36, 45, title, 30, 'start', ink, 700, width - 72)}
${text(36, 76, subtitle, 17, 'start', '#465b78', 400, width - 72)}
${body}</g></svg>\n`
  writeFileSync(file + '.svg', svg)
  await sharp(Buffer.from(svg)).png().toFile(file + '.png')
}

// 类图和包图都使用矩形边界交点，逐线段检查是否穿过第三个节点。
function border(a, b) {
  const dx = b.x - a.x
  const dy = b.y - a.y
  const t = 0.5 / Math.max(Math.abs(dx) / a.w, Math.abs(dy) / a.h)
  return [a.x + dx * t, a.y + dy * t]
}

function crosses([x, y], [u, v], box) {
  let start = 0, end = 1
  for (const [p, delta, half] of [[x - box.x, u - x, box.w / 2], [y - box.y, v - y, box.h / 2]]) {
    if (delta === 0) {
      if (Math.abs(p) > half) return false
    } else {
      const a = (-half - p) / delta, b = (half - p) / delta
      start = Math.max(start, Math.min(a, b))
      end = Math.min(end, Math.max(a, b))
    }
  }
  return start <= end
}

export function connections(boxes, edges) {
  for (const [i, a] of boxes.entries()) {
    for (const b of boxes.slice(i + 1)) {
      if (Math.abs(a.x - b.x) * 2 < a.w + b.w + 24 && Math.abs(a.y - b.y) * 2 < a.h + b.h + 24)
        throw Error('框间距不足 ' + a.name + ' / ' + b.name)
    }
  }
  return edges.map(([from, to, kind = 'open', role, count]) => {
    const a = boxes.find(b => b.name === from), b = boxes.find(b => b.name === to)
    if (!a || !b) throw Error(from + ' → ' + to)
    const start = border(a, b), end = border(b, a)
    for (const other of boxes) {
      if (other !== a && other !== b && crosses(start, end, other))
        throw Error(from + ' → ' + to + ' 穿过 ' + other.name)
    }
    const extendsInterface = kind === 'extends'
    let link = path([start, end], extendsInterface ? 'triangle' : kind, !role && !extendsInterface)
    if (role) {
      const [x, y] = end
      const horizontal = Math.abs(x - b.x) > b.w / 2 - 1
      const dx = Math.sign(a.x - b.x), dy = Math.sign(a.y - b.y)
      const align = dx < 0 ? 'end' : 'start'
      const offset = horizontal ? (dy > 0 ? -12 : 23) : dy * 24 + 6
      const side = horizontal ? dx : dx > 0 ? -1 : 1
      link += text(x + side * 13, y + offset, role, 16, horizontal ? align : side < 0 ? 'end' : 'start')
      if (count) link += horizontal
        ? text(x + dx * 13, y + (dy > 0 ? 31 : -10), count, 15, align)
        : text(x - side * 15, y + offset, count, 15, side < 0 ? 'start' : 'end')
    }
    return link
  }).join('\n')
}

const palette = {
  'Aggregate Root': ['#e5f1ff', '#2375e3'], 'Value Object': ['#e3f6f0', '#188566'],
  'Domain Policy': ['#fff3d8', '#bd7912'], 'Domain Service': ['#efeaff', '#7453bf'],
  'Read Model': ['#edf0f5', '#68778e'],
}

// 成员前的 * 表示静态方法。类图默认只摘录当前用例涉及的成员。
export function node(name, x, y, attrs = '', ops = '', type = '', w = 360) {
  const fields = (attrs || '—').split('|'), methods = (ops || '—').split('|')
  const head = type ? 65 : 50
  const split = head + 20 + fields.length * 25
  const h = split + 20 + methods.length * 25
  const left = x - w / 2, top = y - h / 2
  const [fill, accent] = palette[type] || ['#f6f7f9']
  function rows(items, offset) {
    return items.map((v, i) => {
      const label = text(left + 19, top + offset + 27 + i * 25, v.replace(/^\*/, ''), 17,
        'start', ink, 400, w - 34)
      return v.startsWith('*') ? label.replace('<text ', '<text text-decoration="underline" ') : label
    }).join('')
  }
  const stereotype = name === 'ConstraintRuleType' ? '«interface»  «Domain Policy»' : '«' + type + '»'
  const body = rect(left, top, w, h, 'white', '#343c4a') +
    rect(left, top, w, head, fill, '#343c4a') +
    (accent ? rect(left, top, 5, h, accent, 'none') : '') +
    (type ? text(x, top + 23, stereotype, 15, 'middle', '#405777') : '') +
    text(x, top + head - 18, name, 19, 'middle', ink, 700, w - 24) +
    path([[left, top + split], [left + w, top + split]]) + rows(fields, head) + rows(methods, split)
  return { name, x, y, w, h, body }
}

export function diagram(id, width, height, title, subtitle, boxes, edges, backdrop = '') {
  for (const b of boxes) {
    if (b.x - b.w / 2 < 12 || b.y - b.h / 2 < 90 || b.x + b.w / 2 > width - 12 || b.y + b.h / 2 > height - 12)
      throw Error('越界 ' + b.name)
  }
  return save(id, width, height, title, subtitle, backdrop +
    boxes.map(b => b.body).join('\n') + connections(boxes, edges))
}
