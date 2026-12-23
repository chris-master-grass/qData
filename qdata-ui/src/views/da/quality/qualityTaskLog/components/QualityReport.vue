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
  <div class="quality-report">
    <el-tag v-if="log.successFlag === '1'" type="danger" effect="dark">{{ labels.failure }}</el-tag>
    <el-tag v-else-if="log.successFlag === '2'" type="info">{{ labels.running }}</el-tag>
    <span>{{ labels.logId }} #{{ log.id }}</span>
    <span>{{ labels.ruleCount }} {{ rows.length }}</span>
    <el-tooltip :content="labels.countNote">
      <span>{{ labels.problems }} {{ summary.problems ?? '-' }} / {{ summary.checks ?? '-' }}</span>
    </el-tooltip>
    <template v-for="(count, level) in summary.counts" :key="level">
      <el-tag v-if="count" :type="alertColors[level]">
        {{ labels.levels[level] ?? labels.unknown }} {{ count }}
      </el-tag>
    </template>
    <template v-if="log.successFlag === '0'">
      <el-tag v-if="summary.problems === 0" type="success">{{ labels.noIssues }}</el-tag>
      <span v-else-if="!rows.length">{{ labels.noData }}</span>
    </template>
    <el-button type="primary" plain icon="Download" :loading="exporting"
      :disabled="!['0', '1'].includes(log.successFlag)" @click="download">
      {{ labels.exportBtn }}
    </el-button>
  </div>
</template>

<script setup>
import { computed, ref } from "vue";
import { ElMessage } from "element-plus";
import useDefaultLang from "@/composables/useDefaultLang";
import { qualityLabels } from "../../labels.js";
import { alertColors, reportWorkbook, summarize } from "../report.js";

const props = defineProps({
  log: { type: Object, required: true },
  rows: { type: Array, required: true },
});
const { locale } = useDefaultLang();
const labels = computed(() => qualityLabels(locale.value));
const summary = computed(() => summarize(props.rows));
const exporting = ref(false);

async function download() {
  const { log, rows } = props;
  exporting.value = true;
  try {
    const xlsx = await import("xlsx");
    const book = reportWorkbook(xlsx, log, rows, labels.value);
    xlsx.writeFile(book, `quality-${log.id}.xlsx`);
  } catch (error) {
    ElMessage.error(labels.value.exportError);
  } finally {
    exporting.value = false;
  }
}
</script>

<style scoped>
.quality-report {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  color: var(--el-text-color-regular);
}
.quality-report .el-button {
  margin-left: auto;
}
</style>
