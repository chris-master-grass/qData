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
  <div class="app-container" ref="app-container">
    <el-container>
      <DeptTree
        ref="DeptTreeRef"
        :leftWidth="leftWidth"
        :title="td('dg.dataCategory.treeTitle')"
        type="dataCategory"
        :placeholder="td('dg.dataCategory.treePlaceholder')"
        editable
        :api="tagCatTreeApi"
        :extraParams="tagCatExtraParams"
        @node-click="handleNodeClick"
        @tree-change="handleTreeChange"
      />
      <el-main class="main-content">
        <qt-wrap :columns="tableStore.columns" :tableRef="tableRef">
          <template #search>
            <qt-search-bar
              v-bind="searchStore"
              :params="tableStore.params"
              @query="handleQueryClick"
              @reset="handleResetQueryClick"
            />
          </template>
          <template #actions-data>
            <el-button
              type="primary"
              plain
              icon="Plus"
              @click="handleAdd"
              v-hasPermi="['dg:dataCategory:add']"
            >
              {{ td('common.button.add') }}
            </el-button>

            <el-button
              type="danger"
              plain
              icon="Delete"
              :disabled="!store.rows.length"
              @click="handleDelete"
              v-hasPermi="['dg:dataCategory:remove']"
            >
              {{ td('common.button.delete') }}
            </el-button>

            <el-button
              type="primary"
              plain
              icon="Operation"
              :disabled="!store.rows.length"
              @click="handleBatchLevel"
              v-hasPermi="['dg:dataCategory:edit']"
            >
              {{ td('dg.dataCategory.assignLevel') }}
            </el-button>
          </template>
          <qt-table v-bind="tableStore" ref="tableRef">
            <template #nameDesc="{ row }">
              <div class="name-label task-title">
                <div class="task-title-row">
                  <div class="task-name-ellipsis">
                    <span
                      class="task-name-ellipsis__inner"
                      :title="row.name || '-'"
                    >
                      {{ row.name || "-" }}
                    </span>
                  </div>
                </div>
                <div class="desc-text" :title="row.description || '-'">
                  {{ row.description || "-" }}
                </div>
              </div>
            </template>
            <template #dataLevel="{ row }">
              <div
                style="display: flex; align-items: center"
                v-if="row.dataLevelShortName"
              >
                <LevelBadge :levelData="row.dataLevelShortName" />
              </div>
              <span v-else>-</span>
            </template>
            <template #effectiveFieldCount="{ row }">
              <el-button v-if="checkPermi(['dg:dgdesensitizelist:list'])" link type="primary"
                @click="openSensitive(row)">{{ row.effectiveFieldCount ?? 0 }}</el-button>
              <span v-else>{{ row.effectiveFieldCount ?? 0 }}</span>
            </template>
            <template #priority="{ row }">
              <dict-tag :options="dg_data_priority" :value="row.priority" />
            </template>
            <template #desensitizationRulesFlag="{ row }">
              <el-tag
                :type="row.desensitizationRulesFlag == 1 ? 'primary' : 'danger'"
                :style="
                  row.desensitizationRulesFlag == 1 ? 'cursor: pointer' : ''
                "
                @click="handleViewRule(row)"
              >
                {{ row.desensitizationRulesFlag == 1 ? td('dg.dataCategory.configured') : td('dg.dataCategory.notConfigured') }}
              </el-tag>
            </template>
            <template #status="scope">
              <el-switch v-hasPermi="['dg:dataCategory:edit']"
                v-model="scope.row.validFlag"
                active-color="#13ce66"
                inactive-color="#ff4949"
                :active-value="true"
                :inactive-value="false"
                @change="(e) => handleStatusChange(scope.row.id, scope.row, e)"
              />
            </template>
            <template #handle="{ row }">
              <el-button
                link
                type="primary"
                icon="View"
                @click="handleDetail(row)"
                v-hasPermi="['dg:dataCategory:query']"
              >
                {{ td('common.button.details') }}
              </el-button>
              <el-button
                link
                type="primary"
                icon="Edit"
                @click="handleUpdate(row)"
                :disabled="row.status == 1"
                v-hasPermi="['dg:dataCategory:edit']"
              >
                {{ td('common.button.update') }}
              </el-button>

              <el-popover placement="bottom" :width="150" trigger="click">
                <template #reference>
                  <el-button link type="primary" icon="ArrowDown">
                    {{ td('common.button.more') }}
                  </el-button>
                </template>
                <div style="width: 100px" class="butgdlist">
                  <el-button
                    link
                    type="danger"
                    icon="Delete"
                    :disabled="row.status == 1"
                    @click="handleDelete(row)"
                    v-hasPermi="['dg:dataCategory:remove']"
                  >
                    {{ td('common.button.delete') }}
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    icon="Setting"
                    v-if="checkPermi(['dg:desensitizerules:list'])"
                    @click="handleMapping(row)"
                    style="padding-left: 14px"
                  >
                    {{ td('dg.dataCategory.setDesensitization') }}
                  </el-button>
                </div>
              </el-popover>
            </template>
          </qt-table>
        </qt-wrap>
      </el-main>
    </el-container>

    <!-- New or detailed data classification dialog box -->
    <el-dialog
      :title="title"
      v-model="open"
      width="800px"
      :append-to="$refs['app-container']"
      draggable
    >
      <template #header>
        <span role="heading" aria-level="2" class="el-dialog__title">
          {{ title }}
        </span>
      </template>
      <el-form
        ref="DataCategoryRef"
        :model="form"
        :rules="rules"
        label-width="110px"
        @submit.prevent
       :label-position="labelPosition">
        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('dg.dataCategory.catCode')" prop="catCode" :label-position="labelPosition">
              <el-tree-select
                filterable
                v-model="form.catCode"
                :data="deptOptions"
                :props="{ value: 'code', label: 'name', children: 'children' }"
                value-key="code"
                :placeholder="td('dg.dataCategory.catCodePlaceholder')"
                check-strictly
                @change="handleCatChange"
              />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('dg.dataCategory.categoryName')" prop="name" :label-position="labelPosition">
              <el-input v-model="form.name" :placeholder="td('dg.dataCategory.categoryNamePlaceholder')" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('dg.dataCategory.dataLevel')" prop="dataLevelId" :label-position="labelPosition">
              <el-select
                v-model="form.dataLevelId"
                :placeholder="td('dg.dataCategory.dataLevelPlaceholder')"
              >
                <el-option
                  v-for="opt in dataLevelOptions"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <qt-form-item
              :label="td('dg.dataCategory.priority')"
              prop="priority"
              :tip="{ content: td('dg.dataCategory.priorityTip') }"
            >
              <el-select v-model="form.priority" :placeholder="td('dg.dataCategory.priorityPlaceholder')">
                <el-option
                  v-for="dict in dg_data_priority"
                  :key="dict.value"
                  :label="dict.label"
                  :value="dict.value"
                />
              </el-select>
            </qt-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('dg.dataCategory.shortName')" :label-position="labelPosition">
              <el-input v-model="form.shortName" :placeholder="td('dg.dataCategory.shortNamePlaceholder')" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <qt-form-item
              :label="td('common.texts.status')"
              prop="validFlag"
              :tip="{
                content: td('dg.dataCategory.statusTip'),
              }"
            >
              <el-radio-group v-model="form.validFlag">
                <el-radio :label="false">{{ td('dg.dataCategory.disabledLabel') }}</el-radio>
                <el-radio :label="true">{{ td('dg.dataCategory.enabledLabel') }}</el-radio>
              </el-radio-group>
            </qt-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('common.texts.description')" prop="description" :label-position="labelPosition">
              <el-input
                v-model="form.description"
                type="textarea"
                :placeholder="td('common.form.descriptionPlaceholder')"
                maxlength="500"
                show-word-limit
              />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="24">
            <el-form-item :label="td('common.texts.remark')" prop="remark" :label-position="labelPosition">
              <el-input
                v-model="form.remark"
                type="textarea"
                maxlength="500"
                show-word-limit
                :placeholder="td('common.form.remarkPlaceholder')"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button size="mini" @click="cancel">{{ td('common.button.cancel') }}</el-button>
          <el-button type="primary" size="mini" :loading="submitLoading" @click="submitForm">
            {{ td('common.button.confirm') }}
          </el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      :title="title"
      v-model="openDetail"
      width="800px"
      :append-to="$refs['app-container']"
      draggable
    >
      <template #header>
        <span role="heading" aria-level="2" class="el-dialog__title">
          {{ title }}
        </span>
      </template>
      <el-form
        ref="DataCategoryDetailRef"
        :model="form"
        label-width="110px"
        class="column-form"
       :label-position="labelPosition">
        <el-form-item :label="td('common.texts.number') + ':'" prop="id" :label-position="labelPosition">
          <div class="form-readonly">{{ form.id ?? "-" }}</div>
        </el-form-item>
        <el-form-item :label="td('dg.dataCategory.categoryName')" prop="name" :label-position="labelPosition">
          <div class="form-readonly">{{ form.name ?? "-" }}</div>
        </el-form-item>
        <el-form-item :label="td('dg.dataCategory.catCode')" prop="catName" :label-position="labelPosition">
          <div class="form-readonly">
            {{ form.catName ?? form.catCode ?? "-" }}
          </div>
        </el-form-item>

        <el-form-item :label="td('dg.dataCategory.dataLevel')" prop="dataLevelId" :label-position="labelPosition">
          <div v-if="form.dataLevelId">
            <LevelBadge :levelData="form.dataLevelShortName" />
          </div>
          <div class="form-readonly" v-else>-</div>
        </el-form-item>
        <el-form-item :label="td('dg.dataCategory.priority')" prop="priority" :label-position="labelPosition">
          <dict-tag :options="dg_data_priority" :value="form.priority" />
        </el-form-item>
        <el-form-item :label="td('dg.dataCategory.desensitizationConfig')" prop="desensitizationRulesFlag" :label-position="labelPosition">
          <el-tag
            v-if="form.desensitizationRulesFlag == 1"
            type="primary"
            style="cursor: pointer"
            @click="handleViewRule(form)"
          >
            {{ td('dg.dataCategory.configured') }}
          </el-tag>
          <el-tag v-else type="danger">{{ td('dg.dataCategory.notConfigured') }}</el-tag>
        </el-form-item>
        <el-form-item :label="td('common.texts.status')" prop="validFlag" :label-position="labelPosition">
          <el-tag v-if="form.validFlag === true" type="primary">{{ td('dg.dataCategory.enabledLabel') }}</el-tag>
          <el-tag v-else-if="form.validFlag === false" type="danger"
            >{{ td('dg.dataCategory.disabledLabel') }}</el-tag
          >
        </el-form-item>

        <el-form-item :label="td('common.texts.description')" prop="description" class="row-full" :label-position="labelPosition">
          <div class="form-readonly textarea">
            {{ form.description ?? "-" }}
          </div>
        </el-form-item>
        <el-form-item :label="td('common.texts.remark')" prop="remark" class="row-full" :label-position="labelPosition">
          <div class="form-readonly textarea">{{ form.remark ?? "-" }}</div>
        </el-form-item>
        <el-form-item :label="td('common.texts.createdBy')" prop="createBy" :label-position="labelPosition">
          <div class="form-readonly">{{ form.createBy ?? "-" }}</div>
        </el-form-item>
        <el-form-item :label="td('common.texts.createdTime')" prop="createTime" :label-position="labelPosition">
          <div class="form-readonly">
            {{ parseTime(form.createTime, "{y}-{m}-{d} {h}:{i}") || "-" }}
          </div>
        </el-form-item>
        <el-form-item :label="td('common.texts.updatedBy')" prop="updateBy" :label-position="labelPosition">
          <div class="form-readonly">{{ form.updateBy ?? "-" }}</div>
        </el-form-item>
        <el-form-item :label="td('common.texts.updatedTime')" prop="updateTime" :label-position="labelPosition">
          <div class="form-readonly">
            {{ parseTime(form.updateTime, "{y}-{m}-{d} {h}:{i}") || "-" }}
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="cancel">{{ td('common.button.close') }}</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      :title="td('dg.dataCategory.assignLevel')"
      class="tag-view"
      v-model="batchLevelOpen"
      width="600px"
      :append-to="$refs['app-container']"
      draggable
      destroy-on-close
    >
      <el-form-item :label="td('dg.dataCategory.dataLevel')" :label-position="labelPosition">
        <el-select
          v-model="batchDataLevel"
          :placeholder="td('dg.dataCategory.dataLevelPlaceholder')"
          style="width: calc(100% - 117px)"
        >
          <el-option
            v-for="opt in dataLevelOptions"
            :key="String(opt.value)"
            v-bind="opt"
          />
        </el-select>
        <el-button
          type="primary"
          style="margin-left: 14px"
          plain
          @click="openDataLevelDialog"
          v-hasPermi="['dg:datalevel:add']"
          @mousedown="(e) => e.preventDefault()"
        >
          <i class="iconfont-mini icon-xinzeng mr5"></i>{{ td('dg.dataCategory.addLevel') }}
        </el-button>
      </el-form-item>

      <template #footer>
        <div class="dialog-footer">
          <el-button @click="batchLevelOpen = false">{{ td('common.button.cancel') }}</el-button>
          <el-button type="primary" :loading="submitLoading" @click="submitBatchLevel">{{ td('common.button.confirm') }}</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="ruleOpen" :title="activeCategory?.name + ' · 脱敏规则'" width="78%" append-to-body>
      <div style="display:flex;gap:12px;align-items:center;margin-bottom:16px">
        <el-tag v-for="(scene,id) in scenes" :key="id" :type="matches[id] ? 'success' : 'info'">
          {{ scene }} · {{ matches[id] ? '命中规则 #'+matches[id] : '无生效规则' }}
        </el-tag>
        <el-button type="primary" v-hasPermi="['dg:desensitizerules:add']" @click="editRule()">新增规则</el-button>
      </div>
      <el-table v-loading="ruleLoading" :data="ruleRows" border>
        <el-table-column prop="id" label="ID" width="85" />
        <el-table-column prop="name" label="规则" />
        <el-table-column label="场景">
          <template #default="{row}">{{ String(row.applicationScene).split(',').map(s=>scenes[s] || s).join('、') }}</template>
        </el-table-column>
        <el-table-column label="权重" prop="sortOrder" width="84" />
        <el-table-column label="有效期" min-width="180">
          <template #default="{row}">{{ row.effectiveFrom || '不限' }} 至 {{ row.effectiveUntil || '不限' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{row}">{{ row.validFlag ? '启用' : '停用' }}{{ row.conflict ? ' · 冲突' : '' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130">
          <template #default="{row}">
            <el-button v-hasPermi="['dg:desensitizerules:query']" link @click="editRule(row,true)">详情</el-button>
            <el-button v-hasPermi="['dg:desensitizerules:edit']" link type="primary" @click="editRule(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="ruleTotal>10" layout="total,prev,pager,next" :page-size="10"
        :current-page="rulePage" :total="ruleTotal" @current-change="loadRules" />
    </el-dialog>
    <RuleFormDialog
      ref="ruleDialogRef"
      :append-to="$refs['app-container']"
      :maskRuleOptions="dg_replace_rule"
      :get="getDesensitizeRules"
      :add="addDesensitizeRules"
      :update="updateDesensitizeRules"
      @success="handleDialogSuccess"
    />
    <DataLevelDialog
      v-model:open="dataLevelDialogOpen"
      :title="dataLevelDialogTitle"
      @success="loadDataLevelOptions"
    />
  </div>
</template>

<script setup name="DataCategory">
import request from '@/utils/request'
import { useRouter } from 'vue-router'
import { checkPermi } from "@/utils/permission";
import useDefaultLang from "@/composables/useDefaultLang"
import {
  listDataCategory,
  getDataCategory,
  delDataCategory,
  addDataCategory,
  updateDataCategory,
  batchDataLevel as batchDataLevelApi,
} from "@/api/dg/safety/dataCategory/dataCategory.js";
import DeptTree from "@/components/DeptTree/index.vue";
import {
  listDataCategoryCat,
  getDataCategoryCat,
  addDataCategoryCat,
  updateDataCategoryCat,
  delDataCategoryCat,
} from "@/api/dg/safety/dataCategory/dataCategoryCat.js";
import LevelBadge from "@/views/dg/safety/dataLevel/components/LevelBadge.vue";
import DataLevelDialog from "@/views/dg/safety/dataLevel/components/DataLevelDialog.vue";
import { listAllDataLevel } from "@/api/dg/dataLevel/dataLevel";
import {
  listDesensitizeRules,
  getDesensitizeRules,
  addDesensitizeRules,
  updateDesensitizeRules,
  delDesensitizeRules,
} from "@/api/dg/safety/desensitizeRules";
import RuleFormDialog from "@/views/dg/safety/desensitizationRules/components/ruleFormDialog.vue";
import { getCurrentInstance, ref, reactive, toRefs, onMounted } from "vue";

const { td } = useDefaultLang();
const { proxy } = getCurrentInstance();
const submitLoading = ref(false);
const { dg_data_priority, dg_replace_rule } = proxy.useDict(
  "dg_data_priority",
  "dg_replace_rule"
);

const deptOptions = ref([]);
const leftWidth = ref(300); // Initial left width
const store = reactive({
  rows: [],
});
const dataLevelOptions = ref([]);
const dataLevelLoading = ref(false);

const tagCatExtraParams = reactive({ validFlag: true });
const tagCatTreeApi = {
  list: listDataCategoryCat,
  get: getDataCategoryCat,
  add: addDataCategoryCat,
  update: updateDataCategoryCat,
  del: delDataCategoryCat,
};

function handleTreeChange(treeData) {
  if (!Array.isArray(treeData)) {
    deptOptions.value = [];
    return;
  }
  deptOptions.value = treeData.map((node) =>
    String(node?.id) === "0" ? { ...node, code: node?.code ?? "" } : node
  );
}
const tableRef = ref(null);
const tableStore = reactive({
  config: {
    sort: true,
    table: {
      stripe: true,
      rowKey: "id",
      defaultSort: { prop: "create_time", order: "descending" },
      onSelectionChange: function (rows) {
        store.rows = rows;
      },
    },
  },
  columns: [
    { type: "selection", width: 45 },
    { label: td('common.texts.number'), prop: "id", width: 60, sortable: true },
    {
      label: td('dg.dataCategory.nameDesc'),
      prop: "name",
      slot: "nameDesc",
      align: "left",
      minWidth: 220,
    },

    {
      label: td('dg.dataCategory.shortName'),
      prop: "shortName",
      align: "left",
      width: 150,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: td('dg.dataCategory.catCode'),
      prop: "catName",
      align: "left",
      width: 150,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: td('dg.dataCategory.dataLevel'),
      prop: "dataLevelId",
      slot: "dataLevel",
      align: "left",
      width: 150,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: '生效字段数', prop: 'effectiveFieldCount', slot: 'effectiveFieldCount', width: 115,
    },
    {
      label: td('dg.dataCategory.priority'),
      prop: "priority",
      slot: "priority",
      align: "left",
      width: 150,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: td('dg.dataCategory.desensitizationConfig'),
      prop: "desensitizationRulesFlag",
      slot: "desensitizationRulesFlag",
      align: "left",
      width: 150,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: td('common.texts.status'),
      prop: "validFlag",
      slot: "status",
      minWidth: 120,
    },
    {
      label: td('common.texts.createdBy'),
      prop: "createBy",
      width: 120,
      showOverflowTooltip: { effect: "light" },
    },
    {
      label: td('common.texts.createdTime'),
      prop: "createTime",
      width: 150,
      sortable: true,
      sortableKey: "create_time",
      date: true,
    },
    {
      label: td('common.texts.operation'),
      width: 220,
      fixed: "right",
      slot: "handle",
    },
  ],
  func: listDataCategory,
  params: {},
  events: {
    formatParams(params) {
      if (params.isAsc === "ascending") params.isAsc = "asc";
      if (params.isAsc === "descending") params.isAsc = "desc";
      return params;
    },
  },
});

const searchStore = reactive({
  items: [
    {
      label: td('dg.dataCategory.categoryName'),
      prop: "name",
      align: "left",
      component: { is: "input", placeholder: td('dg.dataCategory.categoryNamePlaceholder') },
    },
    {
      label: td('dg.dataCategory.dataLevel'),
      prop: "dataLevelId",
      component: {
        is: "select",
        placeholder: td('dg.dataCategory.dataLevelPlaceholder'),
        options: dataLevelOptions,
      },
    },
    // {
    //   label: "priority",
    //   prop: "priority",
    //   component: {
    //     is: "select",
    //     placeholder: "Please select priority",
    //     options: dg_data_priority,
    //   },
    // },
    {
      label: td('common.texts.status'),
      prop: "validFlag",
      component: {
        is: "select",
        placeholder: td('common.form.statusPlaceholder'),
        options: [
          { label: td('dg.dataCategory.enabledLabel'), value: true },
          { label: td('dg.dataCategory.disabledLabel'), value: false },
        ],
      },
    },
  ],
});

// New handleNodeClick function
function handleNodeClick(data) {
  if (!data || String(data.id) === "0") {
    tableStore.params.catCode = null;
  } else {
    const code = data?.code ?? data?.value ?? null;
    tableStore.params.catCode = code ? code : null;
  }
  tableRef.value.getList();
}

function handleQueryClick() {
  tableRef.value.getList();
}
let DeptTreeRef = ref(null);
function handleResetQueryClick() {
  if (DeptTreeRef.value?.resetTree) {
    DeptTreeRef.value.resetTree();
  }
  tableStore.params.catCode = null;
  tableRef.value.resetQuery();
}

/** Enable disable switch */
function handleStatusChange(id, row, e) {
  const text = e ? td('dg.dataCategory.enabledLabel') : td('dg.dataCategory.disabledLabel');
  let dataForm = {
    id: id,
    validFlag: row.validFlag,
  };
  proxy.$modal
    .confirm(td('dg.dataCategory.confirmStatus', 'Are you sure to "{text}" data category "{name}"?', { text: text, name: row.name }))
    .then(function () {
      return updateDataCategory(dataForm).then(() => {
        proxy.$modal.msgSuccess(td('common.message.msgOpSuccess'));
        tableRef.value.getList();
      });
    })
    .catch(function () {
      row.validFlag = !row.validFlag;
    });
}

const open = ref(false);
const openDetail = ref(false);
const title = ref("");
const batchLevelOpen = ref(false);
const batchDataLevel = ref(null);
const ruleDialogRef = ref(null);
const dataLevelDialogOpen = ref(false);
const dataLevelDialogTitle = ref(td('dg.dataCategory.addLevel'));
const data = reactive({
  form: { icon: null },
  rules: {
    name: [{ required: true, message: td('dg.dataCategory.categoryNameRequired'), trigger: "blur" }],
    catCode: [
      { required: true, message: td('dg.dataCategory.catCodeRequired'), trigger: "change" },
    ],
    dataLevelId: [
      { required: true, message: td('dg.dataCategory.dataLevelRequired'), trigger: "change" },
    ],
    priority: [
      { required: true, message: td('dg.dataCategory.priorityRequired'), trigger: "change" },
    ],
  },
});

const { form, rules } = toRefs(data);

// Cancel button
function cancel() {
  open.value = false;
  openDetail.value = false;
  reset();
}

// form reset
function reset() {
  form.value = {
    id: null,
    catId: null,
    catCode: null,
    name: null,
    dataLevelId: null,
    priority: "MEDIUM",
    validFlag: false,
    description: null,
    remark: null,
  };
  proxy.resetForm("DataCategoryRef");
}

function handleCatChange(code) {
  const findNode = (nodes, code) => {
    for (const node of nodes) {
      if (node.code === code) return node;
      if (node.children) {
        const found = findNode(node.children, code);
        if (found) return found;
      }
    }
    return null;
  };
  const selectedNode = findNode(deptOptions.value, code);
  if (selectedNode) {
    form.value.catId = selectedNode.id;
  } else {
    form.value.catId = null;
  }
}

/** Add button operation */
function handleAdd() {
  reset();
  // If a node is selected in the left tree, prefill the category it belongs to.
  if (tableStore.params.catCode) {
    form.value.catCode = tableStore.params.catCode;
    // You need to find the corresponding catId. You may need to find it from deptOptions.
    const findNode = (nodes, code) => {
      for (const node of nodes) {
        if (node.code === code) return node;
        if (node.children) {
          const found = findNode(node.children, code);
          if (found) return found;
        }
      }
      return null;
    };
    const selectedNode = findNode(deptOptions.value, tableStore.params.catCode);
    if (selectedNode) {
      form.value.catId = selectedNode.id;
    }
  }
  open.value = true;
  title.value = td('dg.dataCategory.addTitle');
}

/** Modify button actions */
function handleUpdate(row) {
  reset();
  const _id = row.id;
  getDataCategory(_id).then((response) => {
    form.value = response.data;
    open.value = true;
    title.value = td('dg.dataCategory.editTitle');
  });
}
/** Detail button operation */
function handleDetail(row) {
  reset();
  const _id = row?.id;
  if (!_id) return;
  getDataCategory(_id).then((response) => {
    form.value = response.data;
    openDetail.value = true;
    title.value = td('dg.dataCategory.detailTitle');
  });
}

/** submit button */
async function submitForm() {
  if (submitLoading.value) return;
  submitLoading.value = true;
  try {
    const valid = await proxy.$refs["DataCategoryRef"].validate().catch(() => false);
    if (!valid) return;
    const editing = form.value.id != null;
    const save = editing ? updateDataCategory : addDataCategory;
    await save(form.value);
    proxy.$modal.msgSuccess(td(editing ? 'common.message.editSuccess' : 'common.message.addSuccess'));
    open.value = false;
    tableRef.value.getList();
  } finally {
    submitLoading.value = false;
  }
}

/** Delete button action */
function handleDelete(row) {
  let _ids = null;
  if (row?.id) {
    _ids = row.id;
  } else {
    _ids = store.rows.map((item) => item.id).join(",");
  }
  if (!_ids) return;

  proxy.$modal
    .confirm(td('dg.dataCategory.confirmDeleteId', 'Are you sure to delete item with ID "{id}"?', { id: _ids }))
    .then(function () {
      return delDataCategory(_ids);
    })
    .then(() => {
      tableRef.value.getList();
      proxy.$modal.msgSuccess(td('common.message.deleteSuccess'));
    })
    .catch(() => {});
}

async function loadDataLevelOptions() {
  dataLevelLoading.value = true;
  try {
    const res = await listAllDataLevel({});
    const rows = Array.isArray(res?.data) ? res.data : res?.data?.rows || [];
    dataLevelOptions.value = rows.map((r) => ({
      ...r,
      label: r?.shortName || r?.name || "-",
      value: r?.id,
    }));
  } finally {
    dataLevelLoading.value = false;
  }
}

function openDataLevelDialog() {
  dataLevelDialogTitle.value = td('dg.dataCategory.addLevel');
  dataLevelDialogOpen.value = true;
}

function handleBatchLevel() {
  if (!store.rows.length) return;
  batchDataLevel.value = null;
  batchLevelOpen.value = true;
  loadDataLevelOptions();
}

async function submitBatchLevel() {
  if (submitLoading.value) return;
  if (!batchDataLevel.value) {
    proxy.$modal.msgWarning(td('dg.dataCategory.selectLevelRequired'));
    return;
  }
  submitLoading.value = true;
  try {
    await batchDataLevelApi({
      ids: store.rows.map((r) => r.id),
      dataLevelId: batchDataLevel.value,
    });
    proxy.$modal.msgSuccess(td('dg.dataCategory.setSuccess'));
    batchLevelOpen.value = false;
    tableRef.value.getList();
  } finally {
    submitLoading.value = false;
  }
}

const router = useRouter()
function openSensitive(row) {
  router.push({path:'/da/security/sensitiveList', query:{dataCategoryId:String(row.id),effectiveOnly:'true'}})
}
const scenes = {'1':'资产预览','3':'API 输出','4':'资产导出'}
const activeCategory = ref(), ruleOpen = ref(false), ruleLoading = ref(false), ruleRows = ref([])
const matches = ref({}), rulePage = ref(1), ruleTotal = ref(0)
let rulesRequest = 0
async function loadRules(page) {
  const seq = ++rulesRequest
  const dataCategoryId = activeCategory.value.id
  ruleLoading.value = true
  ruleRows.value = []
  matches.value = {}
  try {
    const [rules,winners] = await Promise.all([
      listDesensitizeRules({dataCategoryId,pageNum:page,pageSize:10}),
      request({url:'/dg/desensitizeRules/matches/'+dataCategoryId})
    ])
    if(seq!==rulesRequest) return
    ruleRows.value = rules.data.rows
    ruleTotal.value = rules.data.total
    rulePage.value = page
    matches.value = winners.data
  } finally { if(seq===rulesRequest) ruleLoading.value=false }
}
function handleMapping(row) {
  if (!row?.id || !checkPermi(['dg:desensitizerules:list'])) return
  activeCategory.value = row
  ruleOpen.value = true
  loadRules(1)
}
function handleViewRule(row) { handleMapping(row) }
function editRule(row,readonly=false) {
  ruleDialogRef.value?.open(row ? {id:row.id,readonly,title:readonly?'规则详情':'编辑规则'}
    : {title:'新增脱敏规则',form:{dataCategoryId:activeCategory.value.id}})
}
function handleDialogSuccess() {
  if (ruleOpen.value) loadRules(rulePage.value)
  tableRef.value.getList()
}

loadDataLevelOptions();
</script>

<style scoped lang="scss">
</style>
