<template>
  <section v-loading="loading" class="version-management">
    <el-alert v-if="failed" :title="labels.unavailable" type="error" :closable="false">
      <el-button link type="primary" @click="load">{{ labels.retry }}</el-button>
    </el-alert>
    <template v-else>
      <el-space wrap style="margin: 0 0 14px">
        <el-tag v-if="pinned">{{ labels.pinned }} #{{ pinned }}</el-tag>
        <el-select v-model="base" :placeholder="labels.base" style="width:220px" clearable>
          <el-option v-for="v in choices" :key="v.id" :value="v.id" :label="v.version+' · #'+v.id" />
        </el-select>
        <el-select v-model="target" :placeholder="labels.target" style="width:220px" clearable>
          <el-option v-for="v in choices" :key="v.id" :value="v.id" :label="v.version+' · #'+v.id" />
        </el-select>
        <el-button type="primary" :disabled="!base || !target || base===target" @click="compare">{{ labels.compare }}</el-button>
        <el-popconfirm :title="labels.confirm" @confirm="publish">
          <template #reference><el-button v-hasPermi="['mc:metadata:table:edit']" :disabled="!choices.length">{{ labels.publish }}</el-button></template>
        </el-popconfirm>
      </el-space>
      <el-alert v-if="error" :title="error" type="error" @close="error=''" />
      <el-table v-if="diff" :data="diff" :empty-text="labels.same" border style="margin-bottom:16px">
        <el-table-column prop="field" :label="labels.field" />
        <el-table-column :label="labels.kind" width="110"><template #default="{ row }">{{ labels[row.kind] }}</template></el-table-column>
        <el-table-column v-for="key in ['before','after']" :key="key" :label="labels[key]">
          <template #default="{row}"><div v-for="name in Object.keys({...row.before,...row.after})" :key="name">
            {{ labels[name] || name }} · {{ row[key][name] ?? '—' }}
          </div></template>
        </el-table-column>
      </el-table>
      <el-table :data="rows" row-key="id" :empty-text="loading ? '…' : labels.empty" stripe>
        <el-table-column v-for="col in columns" :key="col.key" :label="td(col.label)"
          :min-width="col.width" show-overflow-tooltip>
          <template #default="{ row }">{{ row[col.key] || '—' }}</template>
        </el-table-column>
        <el-table-column :label="labels.snapshot" min-width="140">
          <template #default="{ row }"><el-tag :type="row.complete ? 'success' : 'warning'">
            {{ row.complete ? labels.complete + ' · ' + row.snapshotSize : labels.pending }}
          </el-tag></template>
        </el-table-column>
        <el-table-column :label="td('common.texts.operation')" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="inspect(row)">{{ td('common.button.details') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="total > 10" v-model:current-page="page" v-model:page-size="size"
        :total="total" :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
        @size-change="page = 1" />
    </template>
    <el-dialog :model-value="!!selected" @close="selected = null" width="60%"
      :title="td('meta.unreleased.structured.table.detail.versionDetail')">
      <el-descriptions v-if="selected" :column="1" border>
        <el-descriptions-item v-for="col in columns" :key="col.key" :label="td(col.label)">
          {{ selected[col.key] || '—' }}
        </el-descriptions-item>
      </el-descriptions>
      <el-table v-if="fields.length" :data="fields">
        <el-table-column prop="columnName" :label="labels.field" />
        <el-table-column prop="columnType" :label="labels.type" />
        <el-table-column prop="columnLength" :label="labels.length" />
        <el-table-column prop="columnComment" :label="labels.comment" />
      </el-table>
    </el-dialog>
  </section>
</template>

<script setup name="VersionManagement">
import { ref, computed, watch } from "vue";
import useDefaultLang from "@/composables/useDefaultLang";
import { listTableVersions, compareVersions, snapshotColumns, updateTableStatus } from "@/api/mc/unreleased/table";
import zh from "@/locales/zh-CN/team/metadata";
import en from "@/locales/en-US/team/metadata";
import ja from "@/locales/ja-JP/team/metadata";

const props = defineProps({ detail: { type: Object, required: true }, released: Boolean });
const { td, locale } = useDefaultLang();
const labels = computed(() => ({ "zh-CN": zh, "en-US": en, "ja-JP": ja }[locale.value] || zh));
const columns = [
  { key: "version", label: "meta.unreleased.structured.table.detail.version", width: 175 },
  { key: "tableName", label: "meta.released.structured.table.tableName", width: 200 },
  { key: "updateType", label: "meta.unreleased.structured.table.detail.updateType", width: 110 },
  { key: "updateMsg", label: "meta.unreleased.structured.table.detail.updateMsg", width: 210 },
  { key: "createBy", label: "common.texts.createdBy", width: 110 },
  { key: "createTime", label: "common.texts.createdTime", width: 180 },
];
const page = ref(1), size = ref(10), rows = ref([]), total = ref(0);
const selected = ref(null), loading = ref(false), failed = ref(false);
const base = ref(), target = ref(), pinned = ref(), diff = ref(), error = ref(""), fields = ref([])
const versions = ref([])
const choices = computed(() => versions.value.filter(v => v.complete))
let revision = 0, sequence = 0
watch([base,target], () => { sequence++; diff.value = null; error.value = "" })
async function compare() {
  const n = ++sequence
  try {
    const { data } = await compareVersions({ tableId: props.detail.id, baseLogId: base.value, targetLogId: target.value })
    if (n === sequence) diff.value = data.changes
  } catch (e) { if (n === sequence) error.value = e?.msg || labels.unavailable }
}
async function inspect(row) {
  selected.value = row
  fields.value = []
  if (!row.complete) return
  try {
    const { data } = await snapshotColumns(row.id, props.detail.id)
    if (selected.value?.id === row.id) fields.value = data
  } catch { if (selected.value?.id === row.id) error.value = labels.unavailable }
}
async function publish() {
  const id = props.detail.id
  await updateTableStatus({ id, status: '1' })
  if (id === props.detail.id) window.location.reload()
}
async function load() {
  const request = ++revision;
  const { id, datasourceId, dbId } = props.detail;
  rows.value = [];
  selected.value = null;
  failed.value = false;
  loading.value = true;
  try {
    if (!id) throw new Error();
    const { data } = await listTableVersions({
      tableId: id, datasourceId, dbId, released: props.released, pageNum: page.value, pageSize: size.value,
    });
    if (request !== revision) return;
    if (!Array.isArray(data?.rows) || data.rows.some(row => String(row.tableId) !== String(id))) throw new Error();
    rows.value = data.rows;
    if (props.released && data.rows.length === 0) error.value = labels.pending
    versions.value = [...new Map([...versions.value,...data.rows].map(v=>[v.id,v])).values()]
    if (props.released) {
      const current = await listTableVersions({tableId:id, datasourceId, dbId, pageNum:1, pageSize:10})
      if (request !== revision) return
      versions.value = [...new Map([...versions.value,...current.data.rows].map(v=>[v.id,v])).values()]

    }
    total.value = Number(data.total);
  } catch {
    if (request === revision) failed.value = true;
  } finally {
    if (request === revision) loading.value = false;
  }
}
watch(() => [props.detail.id, props.released], () => { page.value = 1; total.value = 0; base.value = target.value = undefined; versions.value = []; pinned.value = props.detail.releasedLogId; sequence++; diff.value = null; error.value = "" }, { immediate:true });
watch([() => props.detail.id, () => props.released, page, size], load, { immediate: true });
</script>
