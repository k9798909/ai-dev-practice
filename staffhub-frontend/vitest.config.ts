import { fileURLToPath } from 'node:url'
import { mergeConfig, defineConfig, configDefaults } from 'vitest/config'
import viteConfig from './vite.config.ts'

export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: 'jsdom',
      exclude: [...configDefaults.exclude, 'e2e/**'],
      root: fileURLToPath(new URL('./', import.meta.url)),
      server: {
        deps: {
          // 讓 Vite 轉換 Element Plus 及其內部 CJS 相依（如 async-validator），與瀏覽器建置行為一致
          inline: ['element-plus'],
        },
      },
    },
  }),
)
