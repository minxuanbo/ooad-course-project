import { readFileSync } from 'node:fs'
import ts from 'typescript'

/** 在隔离上下文中运行正式脚本。导入的运行时依赖由各用例提供。 */
export function loadScript(url) {
  const file = readFileSync(url, 'utf8')
  const source = url.pathname.endsWith('.vue')
    ? file.match(/<script setup[^>]*>([\s\S]*?)<\/script>/)[1]
    : file
  const isolated = source.replace(/^import .*$/gm, '').replace(/^export /gm, '')
  return ts.transpileModule(isolated, {
    compilerOptions: { target: ts.ScriptTarget.ES2022 },
  }).outputText
}
