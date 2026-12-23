import { measure, path, rect, save, text } from './uml-svg.mjs'

const red = '#c12a35'
const half = 7
const gap = 86
const caller = 'obj: 调用者'

// 回调和嵌套调用共用执行栈。短条的顶边就是同步消息的终点。
export function sequence(service, signature, participants) {
  const names = [caller, 'service: ' + service, ...participants]
  let width = 0, y = 218, number = 0, headers = '', frames = '', bars = '', arrows = ''
  const centers = names.map((s, i) => {
    const meta = s.startsWith(': ')
    const w = Math.max(i ? 296 : 224, Math.ceil(measure(s) * 17) + 42)
    const x = width + w / 2 + 22
    width += w + 44
    headers += rect(x - w / 2, 108, w, 70, 'white', '#485465', 3)
    if (meta) headers += text(x, 133, '«MetaClass»', 15, 'middle')
    headers += text(x, meta ? 160 : 150, s, 17, 'middle', '#13233b', 700, w - 20)
    return x
  })
  // 最右侧对象也可能自调用，预留回折和消息标签的位置。
  width += 128
  let depth = 0
  const active = names.map(() => [])
  function current(i) {
    const bar = active[i].at(-1)
    if (!bar) throw Error('没有激活的执行条 ' + names[i])
    return bar.x
  }
  function open(i) {
    const x = centers[i] + active[i].length * half
    active[i].push({ x, y })
    return x
  }
  function close(i, bottom) {
    const bar = active[i].pop()
    if (bottom <= bar.y) throw Error('无效执行区间')
    // 先关闭的内层执行条在视觉上覆盖父条的一半。
    bars = rect(bar.x - half, bar.y, 2 * half, bottom - bar.y) + bars
  }
  function labelBetween(a, b, message, color, size) {
    // 让标签避开穿越中的执行条，优先利用接收方一侧的空隙。
    const lo = Math.min(a, b), hi = Math.max(a, b)
    const stops = [lo, ...active.flat().map(bar => bar.x).filter(x => x > lo && x < hi), hi]
      .sort((u, v) => u - v)
    const gaps = stops.slice(1).map((end, i) => ({ start: stops[i], end, width: end - stops[i] }))
    const slot = gaps.sort((u, v) => v.width - u.width)[0]
    return text((slot.start + slot.end) / 2, y - 12, message, size, 'middle', color, 400, slot.width - 34)
  }
  function call(from, to, label, nested) {
    const a = current(from), self = from === to
    if (self) y += 36
    const b = open(to)
    const sign = b > a ? 1 : -1
    const message = ++number + '. ' + label
    const start = a + half * sign
    if (self) {
      arrows += path([[start, y - 36], [start + 100, y - 36], [start + 100, y], [b + half, y]], 'filled')
      arrows += text(start + 12, y - 48, message, 16)
    } else {
      arrows += path([[start, y], [b - sign * half, y]], 'filled')
      arrows += labelBetween(a, b, message, '#26405d', 17)
    }
    y += gap
    if (nested) nested()
    close(to, y - (nested ? 22 : 44))
    if (nested) y += 14
  }
  function exception(from, to, name) {
    const a = current(from), b = current(to)
    arrows += path([[a - half, y], [b + half, y]], 'exception', true, red) +
      labelBetween(a, b, '«exception» ' + name, red, 16)
    y += gap
  }
  function fragment(kind, guard, first, last, body) {
    const left = centers[first] - 110 + 14 * depth, right = Math.min(width - 22, centers[last] + 272) - depth * 24
    const top = y - 32
    y += 56
    depth++
    body()
    depth--
    const bottom = y - 12
    frames += rect(left, top, right - left, bottom - top, 'none', '#828d9c') +
      path([[left, top + 36], [left + 44, top + 36], [left + 62, top + 20], [left + 62, top]]) +
      text(left + 10, top + 24, kind, 16, 'start', '#172235', 700) +
      text(centers[first] + 35, top + 25, '[' + guard + ']', 16, 'start', '#344d6b')
    y += 44
  }
  async function draw(id, summary, note, action) {
    open(0)
    call(0, 1, signature, action)
    close(0, y)
    const lifelines = centers.map(x => path([[x, 178], [x, y + 16]], '', true, '#b9c5d3')).join('')
    const caption = rect(42, y + 40, width - 84, 90, 'white', '#b2bfce', 7) +
      text(64, y + 73, '设计差异', 18, 'start', '#152033', 700) + text(64, y + 108, note)
    await save(id, width, y + 160, service + '.' + signature.split('(')[0] + ' Sequence Diagram',
      summary, headers + lifelines + frames + bars + arrows + caption)
  }
  return { draw, call, exception, fragment }
}
