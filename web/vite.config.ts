import { readFile } from 'node:fs/promises'
import tailwindcss from '@tailwindcss/vite'
import subsetFont from 'subset-font'
import { defineConfig, type Plugin } from 'vite'
import { uiEmphasis, uiLabels } from './src/uiText.ts'

// The reader header and Settings share these two faces. New characters outside
// these ranges still use the full Fontsource family, just like the passage.
async function uiFace(variant: '400Regular' | '600SemiBold', labels: Record<string, string>) {
  const file = `@expo-google-fonts/noto-sans-jp/${variant}/NotoSansJP_${variant}.ttf`
  const source = await readFile(new URL(import.meta.resolve(file)))
  // Leave Latin, Cyrillic and digits to Inter.
  const japanese = /[\p{scx=Han}\p{scx=Hiragana}\p{scx=Katakana}\u3000-\u303f\uff01-\uff60]/gu
  const chars = [...new Set(Object.values(labels).join('').match(japanese))].sort()
  const font = await subsetFont(source, chars.join(''), { targetFormat: 'woff2' })
  const ranges = chars.map((char) => `U+${char.codePointAt(0)!.toString(16)}`)
  return `@font-face {
    font-family: "Noto Sans JP UI";
    font-weight: ${parseInt(variant, 10)};
    font-display: swap;
    src: url(data:font/woff2;base64,${font.toString('base64')}) format("woff2");
    unicode-range: ${ranges.join(', ')};
  }`
}

const uiFonts: Plugin = {
  name: 'noto-ui',
  resolveId(id) {
    if (id === 'virtual:noto-ui.css') return '\0' + id
  },
  async load(id) {
    if (id !== '\0virtual:noto-ui.css') return
    return [
      await uiFace('400Regular', uiLabels),
      await uiFace('600SemiBold', uiEmphasis),
    ].join('\n')
  },
}

export default defineConfig({ plugins: [tailwindcss(), uiFonts] })
