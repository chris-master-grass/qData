<!--
  Copyright © 2025-present Jiangsu Qiantong Technology Co., Ltd.

  This file is part of qData Data Middle Platform (Open Source Edition).

  qData is licensed under Apache License 2.0 with additional qData terms.
  You may use qData for commercial purposes, but you may not remove, hide,
  modify, or replace the qData logo, copyright notices, license notices,
  or attribution information without a separate commercial license.

  White-label use, OEM distribution, rebranding, or presenting qData as
  another product requires separate commercial authorization from
  Jiangsu Qiantong Technology Co., Ltd.

  Business License: https://community.qdata.tech/business/policy.html
  See the LICENSE file in the project root for full license information.
-->

<template>
  <div class="app-container" ref="app-container" v-if="dsApiDetail">
    <div class="pagecont-top" v-show="showSearch" style="padding-bottom:15px">
      <div class="infotop">
        <div class="infotop-title mb15">
          {{ dsApiDetail.name }}
        </div>
        <el-row :gutter="2">
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{ td('common.texts.number') }}</div>
              <div class="infotop-row-value">{{ dsApiDetail.id }}</div>
            </div>
          </el-col>
          <el-col :span="8">
              <div class="infotop-row border-top">
                  <div class="infotop-row-lable">{{ td('ds.api.apiDetail.belongingCategory') }}</div>
                  <div class="infotop-row-value">
                      {{ dsApiDetail.catName || '-' }}
                  </div>
              </div>
          </el-col>
          <el-col :span="8">
              <div class="infotop-row border-top">
                  <div class="infotop-row-lable">{{ td('common.texts.status') }}</div>
                  <div class="infotop-row-value">
                      <dict-tag :options="sys_disable" :value="dsApiDetail.status" />
                  </div>
              </div>
          </el-col>
          <el-col :span="8" style="margin: 2px 0;">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{ td('ds.api.apiDetail.apiVersion') }}</div>
              <div class="infotop-row-value">
                {{ dsApiDetail.apiVersion || '-' }}
              </div>
            </div>
          </el-col>
          <el-col :span="8" style="margin: 2px 0;">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{td('ds.api.apiDetail.requestMethod')}}</div>
              <div class="infotop-row-value">
                <dict-tag :options="ds_api_bas_info_api_method_type" :value="dsApiDetail.reqMethod" />
              </div>
            </div>
          </el-col>
          <el-col :span="8" >
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{ td('ds.api.apiDetail.returnResultType') }}</div>
              <div class="infotop-row-value">
                <dict-tag :options="ds_api_bas_info_res_data_type" :value="dsApiDetail.resDataType" />
              </div>
            </div>
          </el-col>
          <el-col :span="24" >
              <div class="infotop-row border-top">
                  <div class="infotop-row-lable">{{ td('common.texts.description') }}</div>
                  <div class="infotop-row-value">
                     <span class="ellipsis-2">
                         {{ dsApiDetail.description || '-' }}
                     </span>
                  </div>
              </div>
          </el-col>
          <el-col :span="8" style="margin: 2px 0;">
              <div class="infotop-row border-top">
                  <div class="infotop-row-lable">{{ td('common.texts.createdBy') }}</div>
                  <div class="infotop-row-value">{{ dsApiDetail.createBy || '-' }}</div>
              </div>
          </el-col>
          <el-col :span="8" style="margin: 2px 0;">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{ td('common.texts.createdTime') }}</div>
              <div class="infotop-row-value">{{ parseTime(dsApiDetail.createTime, '{y}-{m}-{d} {h}:{i}') }}</div>
            </div>
          </el-col>

          <el-col :span="8" style="margin: 2px 0;">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{td('ds.api.apiDetail.apiRequestAddress')}}</div>
              <div class="infotop-row-value">
                {{ endpoint || '-' }}
              </div>
            </div>
          </el-col>
          <el-col :span="24" >
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">{{ td('common.texts.remark') }}</div>
              <div class="infotop-row-value">
                {{ dsApiDetail.remark || '-' }}
              </div>
            </div>
          </el-col>
        </el-row>

      </div>
    </div>

    <div class="pagecont-bottom">
      <el-tabs v-model="activeName" class="demo-tabs">
        <el-tab-pane :label="td('ds.api.apiDetail.parameterInfo')" name="1">
          <component-one :form2="form2" v-if="activeName === '1'"></component-one>
        </el-tab-pane>
        <el-tab-pane :label="td('ds.api.apiDetail.testInfo')" name="2">
          <component-two :form1="form1" v-if="activeName === '2'"></component-two>
        </el-tab-pane>
        <el-tab-pane v-if="endpoint && ['1', '2'].includes(String(dsApiDetail.apiServiceType))"
                     :label="labels.document" name="docs">
          <section class="api-guide">
            <h3>{{ labels.token }}</h3>
            <p>{{ labels.usage }}</p>
            <pre>POST {{ baseUrl }}/oauth2/client_token
Content-Type: application/x-www-form-urlencoded

grant_type=client_credentials&amp;client_id={client_id}&amp;client_secret={client_secret}</pre>
            <h3>{{ labels.request }}</h3>
            <p v-if="paged">{{ labels.page }}</p>
            <pre>{{ example.request }}</pre>
            <h3>{{ labels.response }}</h3>
            <pre>{{ example.response }}</pre>
            <p>{{ labels.errors }}</p>
            <p><strong>{{ labels.limits }}</strong> · {{ limitNote }}</p>
          </section>
        </el-tab-pane>
      </el-tabs>
    </div>

  </div>
</template>

<script setup name="DsApi">
import { getDsApi } from "@/api/ds/api/api.js";
import { onBeforeRouteLeave, useRoute } from 'vue-router';
import ComponentOne from "@/views/ds/api/detail/parameter.vue";
import ComponentTwo from "@/views/ds/api/detail/simulation.vue";
import useDefaultLang from "@/composables/useDefaultLang";

import zh from '@/locales/zh-CN/team/data-service'
import en from '@/locales/en-US/team/data-service'
import ja from '@/locales/ja-JP/team/data-service'
const { td, locale } = useDefaultLang();
const labels = computed(() => ({ 'zh-CN': zh, 'en-US': en, 'ja-JP': ja }[locale.value] || zh));
const { proxy } = getCurrentInstance();
const { ds_api_log_status, ds_api_bas_info_api_service_type,
    ds_api_bas_info_api_method_type, ds_api_bas_info_res_data_type,sys_disable }
    = proxy.useDict('ds_api_log_status', 'ds_api_bas_info_api_service_type',
    'ds_api_bas_info_api_method_type', 'ds_api_bas_info_res_data_type','sys_disable');

const activeName = ref('1')
const baseUrl = new URL(import.meta.env.VITE_APP_BASE_API || '/', window.location.origin).href.replace(/\/$/, '')

const showSearch = ref(true);
const route = useRoute();
let id = route.query.id || 1;
// Monitor id changes
watch(
  () => route.query.id,
  (newId) => {
    id = newId || 1;  // If id is empty, the default value 1 is used
    getDsApiDetailById();

  },
  { immediate: true }  // `immediate` is true, which means that a watch will be executed immediately when the page is loaded.
);
const data = reactive({
  dsApiDetail: {
  },
  form: {},
  form1: {

  },
  form2: {},
});

const { dsApiDetail, rules, form1, form2 } = toRefs(data);
const endpoint = computed(() => {
  const { apiVersion, apiUrl } = dsApiDetail.value
  return apiUrl ? baseUrl + '/services/' + (apiVersion || 'v1.0.0') + '/' + apiUrl.replace(/^\/+/, '') : ''
})
const paged = computed(() => dsApiDetail.value.resDataType == 3)
const limitNote = computed(() => {
  const limit = safeParse(dsApiDetail.value.limitJson, null)
  if (!limit || limit.enable != 1) return labels.value.notSet
  if (!(Number(limit.times) > 0 && Number(limit.seconds) > 0)) return labels.value.configured
  return Number(limit.times) + ' / ' + Number(limit.seconds) + ' s · ' + labels.value.configured
})

// Generate examples from field definitions only. Never copy actual requests, credentials or query results.
const example = computed(() => {
  const body = Object.create(null)
  if (paged.value) Object.assign(body, { pageNum: 1, pageSize: 20 })
  for (const p of form2.value.reqParams || []) {
    if (!p?.paramName || p.paramName === 'client_token') continue
    body[p.paramName] = p.paramName.toUpperCase() === 'STAT_DATE' ? '2026-01-01'
      : ({ 2: 1, 3: 1.25, 4: '2026-01-01', 5: [1, 2] }[p.paramType] ?? '{' + p.paramName + '}')
  }
  const get = dsApiDetail.value.reqMethod == 1
  const query = new URLSearchParams(body).toString()
  const url = endpoint.value + '?client_token={client_token}'
  const request = get ? 'GET ' + url + (query ? '&' + query : '')
    : 'POST ' + url + '\nContent-Type: application/json\n\n' + JSON.stringify(body, null, 2)
  const row = Object.create(null)
  for (const p of form2.value.resParams || []) {
    if (!p?.fieldName) continue
    row[p.fieldName] = /^(2|3|int|integer|decimal|numeric|float|double)/i.test(p.dataType) ? 1 : '…'
  }
  const data = paged.value ? { pageNum: 1, pageSize: 20, total: 1, data: [row] }
    : dsApiDetail.value.resDataType == 2 ? [row] : row
  return { request, response: JSON.stringify({ code: 200, data }, null, 2) }
})

function safeParse(value, fallback) {
  if (!value) return fallback
  if (typeof value !== 'string') return value
  try { return JSON.parse(value) ?? fallback } catch { return fallback }
}

function getDsApiDetailById() {
  const selected = id
  getDsApi(selected).then(({ data: api }) => {
    if (selected !== id) return
    dsApiDetail.value = api
    if (activeName.value === 'docs' && !['1', '2'].includes(String(api.apiServiceType))) activeName.value = '1'
    const definition = {
      ...api,
      reqParams: safeParse(api.reqParams, []),
      resParams: safeParse(api.resParams, []),
      headerJson: safeParse(api.headerJson, [])
    }
    form2.value = definition
    form1.value = { ...definition, executeConfig: safeParse(api.configJson, {}) }
  })
}

onBeforeRouteLeave((to, from) => {
  // Monitor route changes and destroy the current page if the route changes.
  if (to.path !== from.path) {
    console.log("Route changed; destroying the current page")
    form2.value = {}
    form1.value = {}
  }
});

</script>

<style scoped>
.api-guide { padding: 0 16px 16px; line-height: 1.6; }
.api-guide h3 { margin: 16px 0 8px; font-size: 15px; }
.api-guide pre {
  padding: 12px 16px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
