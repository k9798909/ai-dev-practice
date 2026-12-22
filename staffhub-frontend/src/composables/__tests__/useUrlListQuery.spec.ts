import { defineComponent } from 'vue'
import { mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { describe, expect, it } from 'vitest'

import { useUrlListQuery } from '../useUrlListQuery'

async function mountWithQuery(initialPath: string) {
  let api!: ReturnType<typeof useUrlListQuery<{ keyword: string | undefined; status: string | undefined }>>
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/items',
        component: defineComponent({
          setup() {
            api = useUrlListQuery({
              defaults: {
                keyword: '' as string | undefined,
                status: undefined as string | undefined,
              },
            })
            return {}
          },
          template: '<div />',
        }),
      },
    ],
  })
  await router.push(initialPath)
  await router.isReady()
  mount(router.currentRoute.value.matched[0]!.components!.default as object, {
    global: { plugins: [router] },
  })
  return { router, api }
}

describe('useUrlListQuery', () => {
  it('從 route.query 初始化篩選條件與分頁', async () => {
    const { api } = await mountWithQuery('/items?keyword=alice&status=ACTIVE&page=3&size=50')
    expect(api.filters.keyword).toBe('alice')
    expect(api.filters.status).toBe('ACTIVE')
    expect(api.page.value).toBe(3)
    expect(api.size.value).toBe(50)
  })

  it('非法 page / size 時安全回退或夾限', async () => {
    const { api } = await mountWithQuery('/items?page=-2&size=9999')
    expect(api.page.value).toBe(1)
    expect(api.size.value).toBe(100)

    const { api: apiNaN } = await mountWithQuery('/items?page=abc&size=xyz')
    expect(apiNaN.page.value).toBe(1)
    expect(apiNaN.size.value).toBe(20)
  })

  it('syncToUrl 省略空值與預設值，resetFilters 清空並回到第 1 頁', async () => {
    const { router, api } = await mountWithQuery('/items')
    api.filters.keyword = 'bob'
    api.page.value = 2
    await api.syncToUrl()
    expect(router.currentRoute.value.query).toEqual({ keyword: 'bob', page: '2' })

    await api.resetFilters()
    expect(api.filters.keyword).toBe('')
    expect(api.page.value).toBe(1)
    expect(router.currentRoute.value.query).toEqual({})
  })
})
