<template>
  <div class="app-container">
    <guide-tip tip-id="meta/unreleased/structured/table" />
    <el-container>
      <SourceSystemTree
        ref="sourceSystemTreeRef"
        @node-click="handleNodeClick"
        @data-loaded="handleTreeDataLoaded"
      />
      <el-main class="main-content">
        <qt-wrap :columns="tableStroe.columns" :tableRef="tableRef">
          <template #search>
            <qt-search-bar
              v-bind="searchStore"
              :params="tableStroe.params"
              @query="handleQueryClick"
              @reset="handleResetQueryClick"
              :config="{ permi: ['mc:unreleased:structured:table:query'] }"
            />
          </template>
          <template #actions-data>
            <el-switch v-model="tableStroe.params.physical" active-text="按物理表合并" @change="switchMode" />

            <el-button
              type="danger"
              plain
              icon="Delete"
              :disabled="tableStroe.params.physical || !store.rows.length"
              @click="handleDeleteColumnClick"
              v-hasPermi="['mc:metadata:table:remove']"
            >
              {{ td("common.button.delete") }}
            </el-button>
          </template>
          <qt-table v-bind="tableStroe" ref="tableRef">
            <template #domain-name="scope">
              {{ getDomainPath(scope.row.domainId) }}
            </template>

            <template #status="scope">
              <el-switch
                v-if="scope.row.status != undefined"
                :disabled="scope.row.sourceCount > 1 || (scope.row.headerPending == 1 && scope.row.status != 1)"
                v-model="scope.row.status"
                active-value="1"
                inactive-value="0"
                @change="handleStatusChange(scope.row, $event)"
              />
            </template>

            <template #provenance="{ row }">
              <el-button link type="primary" @click="showHistory(row)">表头记录</el-button>
              <el-tag v-if="row.headerPending == 1" type="warning">待复核字段</el-tag>
              <el-tag v-if="row.structureConflict" type="warning">结构不一致</el-tag>
              <el-tag v-if="row.releaseConflict" type="danger">定版不一致</el-tag>
            </template>
            <template #handle="{ row }">
              <el-button v-if="row.sourceCount > 1" type="primary" link @click="showSources(row)">选择来源（{{ row.sourceCount }}）</el-button>
              <template v-else>
              <el-button v-if="row.missingStatus == 1" v-hasPermi="['mc:metadata:table:remove']"
                link type="danger" @click="approveMissing(row)">确认移除</el-button>
              <el-tag v-else-if="row.missingStatus == 2">待复核</el-tag>
              <el-button
                link
                type="primary"
                icon="view"
                @click="handleDetailClick(row)"
                v-hasPermi="['mc:metadata:table:detail']"
              >
                {{ td("common.button.details") }}
              </el-button>
              <el-button
                link
                type="primary"
                icon="Edit"
                :disabled="row.status == 1"
                @click="handleEditClick(row)"
                v-hasPermi="['mc:metadata:table:edit']"
              >
                {{ td("common.button.update") }}
              </el-button>
              <el-popover
                placement="bottom"
                :width="120"
                popper-class="handle-popover"
                trigger="click"
              >
                <template #reference>
                  <el-button link type="primary" icon="ArrowDown">
                    {{ td("common.button.more") }}
                  </el-button>
                </template>
                <el-button
                  link
                  type="danger"
                  icon="Delete"
                  :disabled="row.status == 1"
                  @click="handleDeleteClick(row)"
                  v-hasPermi="['mc:metadata:table:remove']"
                >
                  {{ td("common.button.delete") }}
                </el-button>
                <el-button
                  link
                  type="primary"
                  @click="handleDetailClick(row, 'VersionManagement')"
                >
                  <svg-icon icon-class="meta-version" class="handle-svg-icon" />
                  {{ td("meta.released.structured.table.versionManagement") }}
                </el-button>
              </el-popover>
              </template>
            </template>
          </qt-table>
        </qt-wrap>
      </el-main>
    </el-container>
    <el-dialog v-model="sourcesOpen" title="选择采集来源" width="90%" destroy-on-close>
      <p>首行为合并展示的来源。定版、编辑或移除前，请进入对应的采集任务。</p>
      <el-table :data="sources" border>
        <el-table-column prop="id" label="记录编号" width="105"/>
        <el-table-column prop="taskId" label="任务编号" width="95"/>
        <el-table-column prop="taskName" label="采集任务" min-width="160"/>
        <el-table-column label="调度" :formatter="schedule" min-width="160"/>
        <el-table-column prop="lastCollectedAt" label="最近核验" min-width="175"/>
        <el-table-column prop="columnCount" label="字段数" width="80"/>
        <el-table-column label="版本 / 定版" min-width="130">
          <template #default="{row}">{{ row.version ?? '—' }} / {{ row.status == 1 ? (row.releasedVersion ?? '已定版') : '未定版' }}
            <el-tag v-if="row.headerPending == 1" type="warning">待复核字段</el-tag>
            <el-tag v-if="row.missingStatus > 0" type="danger">来源缺失</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="236">
          <template #default="{row}">
            <el-button link type="primary" @click="handleDetailClick(row)">详情</el-button>
            <el-button link type="primary" @click="showHistory(row)">表头记录</el-button>
            <el-button link type="primary" :disabled="!row.taskId" @click="selectSource(row)">进入任务</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
    <el-dialog v-model="eventsOpen" :title="historyTitle" width="75%" append-to-body>
      <el-table :data="events" border empty-text="暂无仅采集表头的变更记录">
        <el-table-column prop="recordedAt" label="核验时间" min-width="175"/>
        <el-table-column prop="instanceId" label="任务实例"/>
        <el-table-column prop="oldKind" label="原类型"/>
        <el-table-column prop="newKind" label="新类型"/>
        <el-table-column prop="oldComment" label="原注释"/>
        <el-table-column prop="newComment" label="新注释"/>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup name="UnreleasedStructuredTable">
import request from "@/utils/request";
import useDefaultLang from "@/composables/useDefaultLang";
import { reactive, ref, getCurrentInstance, computed } from "vue";
import { listDomain } from "@/api/att/domain/domain.js";
import { getParentLabelPath } from "@/utils/anivia.js";
import {
  listTable,
  delTable,
  updateTableStatus,
  batchDeleteCheck,
} from "@/api/mc/unreleased/table";
import { useRoute, useRouter } from "vue-router";
import { listDb } from "@/api/mc/unreleased/db";
import { versionFilter } from "@/views/meta/versionFilter.mjs";
import SourceSystemTree from "@/views/mc/task/structured/components/SourceSystemTree.vue";
import { ElMessageBox, ElMessage } from "element-plus";

const { td } = useDefaultLang();
const { proxy } = getCurrentInstance();

const router = useRouter();
const route = useRoute();
const sourceSystemTreeRef = ref();
const store = reactive({
  domains: [],
  treeDomains: [],
  rows: [],
  metaDatabases: [],
  metaTables: [],
});

const tableRef = ref(null);
const tableStroe = reactive({
  config: {
    sort: true,
    table: {
      stripe: true,
      rowKey: "id",
      defaultSort: { prop: "createTime", order: "descending" },
      onSelectionChange: function (rows) {
        store.rows = rows;
      },
      onRowDblclick: handleDetailClick,
    },
  },
  columns: [
    {label: "对象", prop: "objectKind", width: 90, formatter: row => row.objectKind === "VIEW" ? "视图" : row.objectKind === "TABLE" ? "表" : "未区分"},
    {label: "来源与变更", slot: "provenance", width: 205},
    {label: "采集任务", prop: "taskName", width: 185},
    {label: "调度", prop: "cronExpression", formatter: schedule, width: 210},
    {label: "最近核验", prop: "lastCollectedAt", width: 185},
    {label: "来源数", prop: "sourceCount", width: 90, formatter: row => row.sourceCount || 1},
    {label: "采集任务编号", prop: "sourceTasks", width: 140, formatter: row => row.sourceTasks || row.taskId},
    {
      type: "selection",
      width: 55,
      hide: false,
    },
    {
      label: td("common.texts.number"),
      prop: "id",
      sortable: true,
      width: 60,
      hide: false,
    },
    {
      label: td("meta.released.structured.table.dbName"),
      prop: "dbName",
      align: "left",
      showOverflowTooltip: {
        effect: "light",
      },
      minWidth: 230,
      hide: false,
    },
    {
      label: td("meta.released.structured.table.tableName"),
      prop: "tableName",
      align: "left",
      showOverflowTooltip: {
        effect: "light",
      },
      minWidth: 240,
      link: {
        external: handleDetailClick,
      },
      hide: false,
    },
    {
      label: td("meta.released.structured.table.tableComment"),
      prop: "tableComment",
      showOverflowTooltip: {
        effect: "light",
      },
      minWidth: 240,
      align: "left",
      hide: false,
    },
    {
      label: td("common.texts.description"),
      prop: "description",
      align: "left",
      width: 240,
      showOverflowTooltip: {
        effect: "light",
      },
      hide: false,
    },
    {
      label: td("meta.released.structured.table.version"),
      prop: "version",
      width: 90,
      hide: false,
    },
    {
      label: td("meta.released.structured.table.sourceSystem"),
      prop: "sourceSystemName",
      width: 240,
      showOverflowTooltip: {
        effect: "light",
      },
      hide: false,
    },
    {
      label: td("common.texts.status"),
      prop: "status",
      width: 90,
      slot: "status",
      hide: false,
    },
    {
      label: td("common.texts.updatedBy"),
      prop: "updateBy",
      width: 120,
      hide: false,
    },
    {
      label: td("common.texts.updatedTime"),
      prop: "updateTime",
      sortable: true,
      width: 160,
      date: true,
      hide: false,
    },
    {
      label: td("common.texts.createdBy"),
      prop: "createBy",
      width: 120,
      hide: false,
    },
    {
      label: td("common.texts.createdTime"),
      prop: "createTime",
      sortable: true,
      width: 160,
      date: true,
      hide: false,
    },
    {
      label: td("common.texts.operation"),
      width: 260,
      fixed: "right",
      slot: "handle",
      hide: false,
    },
  ],
  func: listTable,
  params: {
    dataType: 1,
    physical: false,
  },
  events: {
    formatParams: params => versionFilter(params, "version"),
    formatData: function (data) {
      data.forEach((item) => {
        item.version = proxy.formatVersion(item.version);
      });
      return data;
    },
  },
});

const searchStore = reactive({
  items: [
    {
      label: td("meta.released.structured.table.version"),
      prop: "version",
      component: { is: "input", placeholder: "v0.0.1" },
    },
    {
      label: td("meta.released.structured.table.tableName"),
      prop: "tableName",
      component: {
        is: "input",
      },
    },
    {
      label: td("meta.released.structured.table.tableComment"),
      prop: "tableComment",
      component: {
        is: "input",
      },
    },
    {
      label: td("meta.released.structured.table.dbName"),
      prop: "dbId",
      component: {
        is: "select",
        options: store.metaDatabases,
      },
    },
  ],
});

// Get the source system path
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

function handleTreeDataLoaded({ treeData, flatData }) {
  store.treeDomains = treeData;
}

// Node click event
function handleNodeClick(data) {
  // Clear previous filters
  tableStroe.params.sourceSystemId = data.sourceSystemId;
  tableStroe.params.datasourceId = data.datasourceId;
  tableStroe.params.taskId = undefined;
  tableStroe.params.dbId = undefined;

  if (data.type === "SOURCE") {
    tableStroe.params.sourceSystemId = data.id;
  } else if (data.type === "DATASOURCE") {
    tableStroe.params.datasourceId = data.id;
  } else if (data.type === "DATABASE") {
    tableStroe.params.taskId = data.taskId;
    tableStroe.params.dbId = data.id;
  }
  tableRef.value.getList();
}

// Search button action
async function approveMissing(row) {
  await ElMessageBox.confirm("下次采集仍找不到 " + row.tableName + " 时将移除未发布元数据，确认继续？", "确认缺失对象")
  await request({url: "/mc/table/" + row.id + "/approveMissing", method: "post"})
  handleQueryClick()
}
const sources = ref([]), events = ref([])
const sourcesOpen = ref(false), eventsOpen = ref(false), historyTitle = ref("")
function schedule(row) {
  if (!row.cronExpression) return "无定时计划"
  const state = {0: "未上线", 1: "已上线", 2: "草稿"}[row.scheduleStatus]
  return [row.scheduleEngine, row.cronExpression, state].filter(Boolean).join(" · ")
}
function showSources(row) {
  sources.value = row.sourceRecords
  sourcesOpen.value = true
}
function switchMode() {
  store.rows = []
  handleQueryClick()
}
function selectSource(row) {
  sourcesOpen.value = false
  tableStroe.params.taskId = row.taskId
  tableStroe.params.physical = false
  switchMode()
}
async function showHistory(row) {
  if (row.sourceCount > 1) return showSources(row)
  const result = await request({url: "/mc/table/" + row.id + "/headerEvents", method: "get"})
  historyTitle.value = "表头变更 · 任务 " + row.taskId + " · 记录 " + row.id + "（最近 100 条）"
  events.value = result.data
  eventsOpen.value = true
}
function handleQueryClick() {
  tableRef.value?.getList();
}

// reset button action
function handleResetQueryClick() {
  if (sourceSystemTreeRef.value?.resetTree) {
    sourceSystemTreeRef.value.resetTree();
  }
  tableStroe.params.sourceSystemId = null;
  tableStroe.params.datasourceId = null;
  tableStroe.params.taskId = null;
  tableStroe.params.dbId = null;
  tableRef.value?.resetQuery();
}

// Get a list of library elements
function getMetaDatabases() {
  store.metaDatabases.splice(0, store.metaDatabases.length);
  return listDb({ pageSize: 1000 }).then((res) => {
    res.data.rows.forEach((item) => {
      store.metaDatabases.push({
        value: item.id,
        label: item.dbName,
      });
    });
    return res;
  });
}

// New
function handleAddClick() {
  router.push({
    path: route.path + "/add",
  });
}

// Modify
function handleEditClick(row) {
  router.push({
    path: route.path + "/edit",
    query: {
      id: row.id,
    },
  });
}

// Delete selected row
function handleDeleteColumnClick() {
  if (tableStroe.params.physical || store.rows.some(r => r.sourceCount > 1) || !store.rows.length) return;
  const ids = store.rows.map((item) => item.id);
  store.loading = true;
  batchDeleteCheck(ids).then((res) => {
    const { canDeleteCount, cannotDeleteCount, canDeleteIds } = res.data;
    store.loading = false;
    ElMessageBox.confirm(
      td("meta.unreleased.structured.table.list.confirmBatchDelete", "Can delete {canDelete}, cannot delete {cannotDelete}. Delete the deletable items?", { canDelete: canDeleteCount, cannotDelete: cannotDeleteCount }),
      td("common.message.systemPrompt", "System Prompt"),
      {
        confirmButtonText: td("common.button.confirm", "Confirm"),
        cancelButtonText: td("common.button.cancel", "Cancel"),
        type: "warning",
      }
    )
      .then(() => {
        if (!canDeleteIds.length) {
          ElMessage.success(td("common.message.deleteSuccess"));
          return;
        }
        return delTable(canDeleteIds.toString());
      })
      .then((res) => {
        if (!res) return;
        ElMessage.success(td("common.message.deleteSuccess"));
        tableRef.value.getList();
      });
  });
}

// Delete
function handleDeleteClick(row) {
  ElMessageBox.confirm(
      td("meta.unreleased.structured.table.list.confirmDelete", "Are you sure to delete item with ID {id}?", {id: row.id}),
      td("common.message.systemPrompt", "System Prompt"),
    {
      confirmButtonText: td("common.button.confirm", "Confirm"),
      cancelButtonText: td("common.button.cancel", "Cancel"),
      type: "warning",
    }
  )
    .then(() => {
      return delTable(row.id);
    })
    .then(() => {
      ElMessage.success(td("common.message.deleteSuccess"));
      tableRef.value.getList();
    });
}

// Details
function handleDetailClick(row, tab) {
  if (row.sourceCount > 1) return showSources(row)
  sourcesOpen.value = false
  router.push({
    path: route.path + "/detail",
    query: {
      id: row.id,
      tab: typeof tab === "string" ? tab : undefined,
      table_status: 1,
    },
  });
}

// Switch status
function handleStatusChange(row, status) {
  const action =
    status == 1
      ? td("meta.unreleased.structured.table.list.publish", "Publish")
      : td("meta.unreleased.structured.table.list.unpublish", "Unpublish");
  ElMessageBox.confirm(
      td("meta.unreleased.structured.table.list.confirmStatusChange", "Are you sure to {action} table metadata with ID {id}?", {
        action,
        id: row.id
      }),
    td("common.message.systemPrompt", "System Prompt"),
    {
      confirmButtonText: td("common.button.confirm", "Confirm"),
      cancelButtonText: td("common.button.cancel", "Cancel"),
      type: "warning",
    }
  )
    .then(() => {
      return updateTableStatus({
        id: row.id,
        status,
      });
    })
    .then(() => {
      ElMessage.success(
        td("meta.unreleased.structured.table.list.statusChangeSuccess", "Table metadata with ID {id} {action} successful!", { id: row.id, action })
      );
      row.status = status;
    })
    .catch(() => {
      row.status = status == "1" ? "0" : "1";
    });
}

getMetaDatabases();
</script>
