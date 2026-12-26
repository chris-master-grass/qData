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
  <!-- Asset lineage tab -->
  <div class="containerServer" v-loading="loading">
    <el-alert v-if="error" type="error" title="血缘查询失败，请稍后重试" :closable="false" />
    <div class="lineage-summary" v-if="summary" aria-live="polite">
      上游 {{ summary.up }} 张表 → <strong>{{ summary.name }}</strong> → 下游 {{ summary.down }} 张表
    </div>
    <el-empty :description="td('common.noAssetLineage')" v-if="noData">
    </el-empty>
    <div id="containerServer-container" ref="graphContainer"></div>
    <TeleportContainer />
  </div>
</template>

<script setup name="lineage">
import useDefaultLang from "@/composables/useDefaultLang";
const { td } = useDefaultLang();
import DataProcessingDagNode from "../components/lineageItem.vue";
import { Graph, Path, Edge, Platform } from "@antv/x6";
import { Selection } from "@antv/x6-plugin-selection";
import { register, getTeleport } from "@antv/x6-vue-shape";
import request from "@/utils/request";
import { dataLineage } from "@/api/da/asset/asset";
import { DagreLayout } from '@antv/layout';
const { proxy } = getCurrentInstance();
const props = defineProps({
  metadataId: [String, Number],
  form1: {
    type: Object,
    default: () => ({}),
  },
});

let graph = null;

const initGraph = () => {
  graph = new Graph({
    container: proxy.$refs.graphContainer,
    width: 1644,
    height: 620,
    autoResize: true,
    interactive: true,
    panning: { enabled: true, eventTypes: ["leftMouseDown", "mouseWheel"] },
    mousewheel: { enabled: true, modifiers: "ctrl", factor: 1.1, maxScale: 1.5, minScale: 0.5 },
    highlighting: { magnetAdsorbed: { name: "stroke", args: { attrs: { fill: "#fff", stroke: "#31d0c6", strokeWidth: 4 } } } },
    interacting: { magnetConnectable: false },
    connecting: {
      snap: true,
      allowBlank: false,
      allowLoop: false,
      highlight: true,
      sourceAnchor: { name: "left", args: { dx: Platform.IS_SAFARI ? 4 : 8 } },
      targetAnchor: { name: "right", args: { dx: Platform.IS_SAFARI ? 4 : -8 } },
      createEdge() {
        return graph.createEdge({ shape: "data-processing-curve", attrs: { line: { strokeDasharray: "5 5" } }, zIndex: -1 });
      },
      validateConnection({ sourceMagnet, targetMagnet }) {
        if (!sourceMagnet || sourceMagnet.getAttribute("port-group") === "in") return false;
        if (!targetMagnet || targetMagnet.getAttribute("port-group") !== "in") return false;
        return true;
      },
    },
  });

  graph.use(new Selection({ multiple: true, rubberEdge: true, rubberNode: true, modifiers: "shift", rubberband: true }));
};

Graph.registerConnector("curveConnector", (sourcePoint, targetPoint) => {
  const hgap = Math.abs(targetPoint.x - sourcePoint.x);
  const offset = Math.max(hgap * 0.6, 80); // Control curve bending

  const path = new Path();
  // Use sourcePoint directly as the starting point
  path.appendSegment(Path.createSegment("M", sourcePoint.x, sourcePoint.y));
  // curve control points
  path.appendSegment(Path.createSegment(
    "C",
    sourcePoint.x + offset,
    sourcePoint.y,
    targetPoint.x - offset,
    targetPoint.y,
    targetPoint.x,
    targetPoint.y
  ));

  return path.serialize();
}, true);
Edge.config({
  markup: [
    { tagName: "path", selector: "wrap", attrs: { fill: "none", cursor: "pointer", stroke: "transparent", strokeLinecap: "round" } },
    { tagName: "path", selector: "line", attrs: { fill: "none", pointerEvents: "none" } },
  ],
  connector: { name: "curveConnector" },
  attrs: { wrap: { connection: true, strokeWidth: 10, strokeLinejoin: "round" }, line: { connection: true, stroke: "#A2B1C3", strokeWidth: 1, targetMarker: { name: "classic", size: 6 } } },
});

Graph.registerEdge("data-processing-curve", Edge, true);

register({
  shape: "data-processing-dag-node",
  width: 180,
  height: 48,
  component: DataProcessingDagNode,
  ports: {
    groups: {
      in: { position: "left", attrs: { circle: { r: 4, magnet: true, stroke: "transparent", strokeWidth: 1, fill: "transparent", } } },
      out: { position: { name: "right", args: { dx: -32 } }, attrs: { circle: { r: 4, magnet: true, stroke: "transparent", strokeWidth: 1, fill: "transparent" } } },
    },
  },
});

const TeleportContainer = getTeleport();

const noData = ref(false)
const error = ref(false)
const loading = ref(false)
const summary = ref(null)
let version = 0
function reachable(root, tables, edges, from, to) {
  const seen = new Set([String(root)])
  for (const id of seen) {
    for (const edge of edges) if (String(edge[from]) === id) seen.add(String(edge[to]))
  }
  return tables.filter(t => String(t.id) !== String(root) && seen.has(String(t.id))).length
}
async function getData() {
  const requestId = ++version
  graph.clearCells()
  summary.value = null
  error.value = noData.value = false
  loading.value = true
  try {
    const response = props.metadataId
      ? await request({url: "/mc/table/" + props.metadataId + "/lineage"})
      : await dataLineage(props.form1.id)
    if (requestId === version) renderGraph(response)
  } catch {
    if (requestId === version) error.value = true
  } finally {
    if (requestId === version) loading.value = false
  }
}
function renderGraph(defaultData) {
  const nodes = [];
  const edges = [];
  const tasks = defaultData?.data?.tasks || [];
  const tables = defaultData?.data?.tables || [];
  const rels = defaultData?.data?.rels || [];

  if (tasks.length === 0 && tables.length === 0) {
    noData.value = true;       //
    graph.clearCells();
    loading.value = false;
    return;
  }
  loading.value = false;
  noData.value = false;
  const root = defaultData.data.currentTable
  summary.value = {
    name: root.name || root.tableName,
    up: reachable(root.id, tables, rels, 'endNodeId', 'startNodeId'),
    down: reachable(root.id, tables, rels, 'startNodeId', 'endNodeId')
  }
  tasks.forEach(task => {
    nodes.push({
      id: String(task.id),
      shape: 'data-processing-dag-node',
      label: task.name,
      zIndex: 1,
      data: { ...task, type1: task.type, type: 'TASK', },
    });
  });

  defaultData.data.tables.forEach(table => {
    nodes.push({
      id: String(table.id),
      shape: 'data-processing-dag-node',
      label: table.name,
      zIndex: 1,
      data: { ...table, type: 'TABLE', },
    });
  });

  defaultData.data.rels.forEach((rel, idx) => {
    edges.push({
      id: `edge-${idx}`,
      shape: 'data-processing-curve',
      source: String(rel.startNodeId),
      target: String(rel.endNodeId),
      data: rel.properties,
      zIndex: -1
    });
  });
  nodes.forEach(node => {
    const nodeId = String(node.id)
    const hasChildFromRels = edges.some(e => String(e.source) === nodeId)

    let hasChildFromProps = false
    if (node.data.type === 'TABLE') {
      hasChildFromProps = Array.isArray(node.data.tableToTaskRels) && node.data.tableToTaskRels.length > 0
    } else if (node.data.type === 'TASK') {
      hasChildFromProps = Array.isArray(node.data.taskToTableRels) && node.data.taskToTableRels.length > 0
    }

    const hasChild = hasChildFromRels || hasChildFromProps
    if (hasChild) node.data.leaf = true

    node.data.collapsed = true
  })
  if (nodes.length === 1) {
    graph.fromJSON({ nodes, edges });
    graph.zoomTo(1, { absolute: true, minScale: 0.5, maxScale: 1.5 });
    return;
  }

  const dagreLayout = new DagreLayout({
    type: 'dagre',
    rankdir: 'LR',
    nodesep: 50,
    ranksep: 80,
  });

  const layoutData = dagreLayout.layout({
    nodes: nodes.map(n => ({ id: n.id, width: 180, height: 48 })),
    edges: edges.map(e => ({ source: e.source, target: e.target })),
  });

  layoutData.nodes.forEach(pos => {
    const node = nodes.find(n => n.id === pos.id);
    if (node) {
      node.x = pos.x;
      node.y = pos.y;
      // highlighting: { magnetAdsorbed: { name: "stroke", args: { attrs: { fill: "#fff", stroke: "#31d0c6", strokeWidth: 4 } } } },
    }
  });
  graph.fromJSON({ nodes, edges });
  if (nodes.length != 1) {
    graph.zoomToFit({ padding: 50 });
  }

  graph.select(String(root.id))
}

onMounted(() => {
  initGraph()
  if (props.metadataId || props.form1?.id) getData()
})
watch(() => props.metadataId || props.form1?.id, id => {
  if (graph && id) getData()
})
onBeforeUnmount(() => {
  version++
  graph?.dispose()
  graph = null
})
</script>

<style lang="scss" scoped>
.lineage-summary { padding: 10px; text-align: center; background: var(--el-fill-color-light); }
.containerServer {
  width: 100%;
  height: 620px;
  display: flex;
  flex-direction: column;

  #containerServer-container {
    width: 100%;
    flex: 1;
    min-height: 0;
  }
}
</style>
