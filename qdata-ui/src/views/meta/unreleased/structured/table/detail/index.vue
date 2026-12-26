<template>
  <div class="app-container" v-loading="store.loading">
    <el-alert v-if="store.error" :closable="false" type="warning" :title="labels[store.error]">
      <el-button link type="primary" @click="getDetail">{{ labels.retry }}</el-button>
    </el-alert>
    <template v-else>
    <div class="pagecont-top-wrap">
      <div class="infotop">
        <div class="infotop-title mb15 clearfixs">
          <div class="task-item">
            <div class="task-id">
              {{ getFormatValue(form.id) }}
            </div>
            <div class="task-name">
              {{ getFormatValue(form.tableName) }}
            </div>
            <div>
              <dict-tag
                :options="toValue(dicts.meta_task_status)"
                :value="form.status"
              />
            </div>
          </div>
          <div class="btn-style">
            <el-button
              type="primary"
              plain
              class="fh_btn"
              @mousedown="(e) => e.preventDefault()"
              @click="router.back"
            >
              <svg-icon iconClass="fhs" />{{ td("common.button.return") }}
            </el-button>
          </div>
        </div>

        <el-alert v-if="form.headerPending == 1" title="仅核验了表头，需采集字段后才可定版" type="warning" :closable="false"/>
        <p>采集任务 {{ form.taskName || '—' }}（{{ form.taskId || '—' }}） · 调度 {{ form.cronExpression || '无定时计划' }} · 最近核验 {{ form.lastCollectedAt || '—' }}</p>
        <el-row :gutter="2">
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">
                {{ td("meta.unreleased.structured.table.detail.sourceSystem") }}
              </div>
              <div class="infotop-row-value">
                {{ form.sourceSystemName || "-" }}
              </div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">
                {{ td("meta.unreleased.structured.table.detail.dbType") }}
              </div>
              <div class="infotop-row-value">
                <dict-tag
                  :options="toValue(dicts.datasource_type)"
                  :value="form.dbRespVO?.dbType"
                />
              </div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">
                {{ td("meta.unreleased.structured.table.detail.version") }}
              </div>
              <div class="infotop-row-value">
                {{ released ? (form.releasedVersion ? formatVersion(form.releasedVersion) : labels.pending) : formatVersion(form.version) }}
              </div>
            </div>
          </el-col>
        </el-row>

        <el-row :gutter="2">
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">
                {{ td("meta.unreleased.structured.table.detail.dbName") }}
              </div>
              <div class="infotop-row-value">
                {{ getFormatValue(form.dbName) }}
              </div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="infotop-row border-top">
              <div class="infotop-row-lable">
                {{ td("meta.unreleased.structured.table.detail.tableComment") }}
              </div>
              <div class="infotop-row-value">
                {{ getFormatValue(form.tableComment) }}
              </div>
            </div>
          </el-col>
        </el-row>
      </div>
    </div>

    <div class="pagecont-bottom">
      <el-tabs v-model="store.tab" @tab-change="handleTabChange">
        <el-tab-pane
          v-for="tab in (released ? tabData.filter(t=>t.key==='VersionManagement') : tabData)"
          :label="tab.label"
          :name="tab.key"
          :key="tab.key"
        />
      </el-tabs>

      <component
        v-if="!store.loading"
        :is="tabComponent[released ? 'VersionManagement' : store.tab]"
        :detail="store.form"
        :metadata-id="store.tab === 'LineageAnalysis' ? store.form.id : undefined"
        :released="released"
        type="tab"
      />
    </div>
    </template>
  </div>
</template>
<script setup name="DatabaseDetail">
import useDefaultLang from "@/composables/useDefaultLang";
import {
  computed,
  watch,
  getCurrentInstance,
  nextTick,
  reactive,
  toValue,
  defineAsyncComponent,
} from "vue";
import { useRouter, useRoute } from "vue-router";
import { getTable, listTableVersions } from "@/api/mc/unreleased/table";
import { listDomain } from "@/api/att/domain/domain.js";
import { getParentLabelPath } from "@/utils/anivia.js";

import zh from "@/locales/zh-CN/team/metadata";
import en from "@/locales/en-US/team/metadata";
import ja from "@/locales/ja-JP/team/metadata";
const { td, locale } = useDefaultLang();
const labels = computed(() => ({ "zh-CN": zh, "en-US": en, "ja-JP": ja }[locale.value] || zh));
const released = computed(() => route.query.released === "1" || route.name === "ReleasedStructuredTableDetail");
const tabData = [
  {
    key: "BaseInfo",
    label: td("meta.unreleased.structured.table.detail.baseInfo"),
  },
  {
    key: "ColumnList",
    label: td("meta.unreleased.structured.table.detail.columnList"),
  },
  { key: "LineageAnalysis", label: "表级血缘" },
  {
    key: "VersionManagement",
    label: td("meta.unreleased.structured.table.detail.versionManagement"),
  },
];
const tabComponent = {
  LineageAnalysis: defineAsyncComponent(() => import("@/views/da/asset/detail/table/lineage.vue")),
  BaseInfo: defineAsyncComponent(() => import("./BaseInfo.vue")),
  ColumnList: defineAsyncComponent(() => import("./ColumnList.vue")),
  VersionManagement: defineAsyncComponent(() =>
    import("./VersionManagement.vue")
  ),
};

const { proxy } = getCurrentInstance();
const dicts = proxy.useDict(
  "datasource_type",
  "mc_collect_scope",
  "mc_collect_mode",
  "meta_task_status"
);

const router = useRouter();
const route = useRoute();
if (!route.query.id) router.go(-1);

const store = reactive({
  loading: false,
  form: {},
  treeDomains: [],
  domains: [],
  tab: route.query.tab || "BaseInfo",
  datasources: [],
});

const form = computed(() => store.form);

// Get business domain path
const getDomainPath = computed(() => {
  return function (id) {
    let domainName = getParentLabelPath(store.treeDomains, id, {
      idKey: "id",
      labelKey: "name",
      childrenKey: "children",
    });
    const idx = domainName.indexOf("/");
    return idx == -1 ? domainName : domainName.slice(idx + 1);
  };
});

// Get business domain list
function getDomains() {
  return listDomain().then((res) => {
    store.domains = [...res.data];
    store.treeDomains.splice(0, store.treeDomains.length);
    const domains = {
      id: 0,
      code: 0,
      name: td('common.texts.topNode'),
      children: proxy.handleTree(res.data, "id", "parentId"),
    };
    store.treeDomains.push(domains);
    return res;
  });
}

let revision = 0;
async function getDetail() {
  const request = ++revision;
  const id = route.query.id;
  store.form = {};
  store.error = "";
  store.loading = true;
  try {
    if (!id) throw new Error();
    const { data } = await getTable(id);
    if (request !== revision) return;
    if (!data || String(data.id) !== String(id)) throw new Error();
    if (released.value && String(data.status) !== "1") {
      store.error = "unreleased";
      return;
    }
    const config = data.dbRespVO?.datasource?.datasourceConfig;
    const parsed = typeof config === "string" && config ? JSON.parse(config) : config;
    data.username = parsed?.username;
    if (released.value) {
      const response = await listTableVersions({tableId:id, released:true, pageNum:1, pageSize:1})
      if (request !== revision) return
      const pinned = response.data?.rows?.[0]
      data.tableComment = pinned?.tableComment || labels.pending
      data.releasedLogId = pinned?.id
      store.tab = "VersionManagement"
    }
    store.form = data;
  } catch {
    if (request === revision) store.error = "unavailableTable";
  } finally {
    if (request === revision) store.loading = false;
  }
}

// switch tab
function handleTabChange(tab) {
  router.push({
    query: {
      ...route.query,
      tab,
    },
  });
}

watch(() => [route.query.id, released.value], () => {
  if (!route.query.id) return;
  store.tab = route.query.tab || "BaseInfo";
  getDetail();
}, { immediate: true });
watch(() => route.query.tab, tab => { store.tab = tab || "BaseInfo"; });
</script>

<style lang="scss" scoped>
.app-container {
  min-height: auto;
  --el-text-color-regular: inherit;
}
</style>
