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
  <div class="app-container stagingIndex">
    <el-row :gutter="15">
      <el-col :xs="24" :sm="24" :md="18" :lg="18" class="home-gutter">
        <div class="userInfo module-1">
          <div class="info-main">
            <img :src="userStore.avatar" alt="" class="avatar" />
            <div class="info-con">
              <div class="info-con-name">{{ greeting }}，{{ nickName }} ，{{ message }}</div>
              <div class="info-con-desc">
                <span style="color: var(--el-color-primary)">{{ td('sys.dashboard.admin') }}</span>
                <el-divider direction="vertical" />
                {{ xljtcont }}
              </div>
            </div>
            <div class="info-btns">
              <!-- <a href="/user/profile" class=""> -->
              <el-button type="primary" class="info-btn-dft" plain size="large" @click="goprofile"
                style="background: #135afb; color: #fff; font-size: 14px">
                {{ td('sys.dashboard.personalCenter') }}
              </el-button>
              <el-button auto-insert-space @click="logout" type="primary" class="info-btn-dft info-btn-dfts" plain
                size="large" style="color: #135afb">
                {{ td('sys.dashboard.logout') }}
              </el-button>
            </div>
          </div>
        </div>
      </el-col>
      <el-col :xs="24" :sm="24" :md="6" :lg="6" class="home-gutter">
        <div class="module-2">
<!--          <iframe width="100%" scrolling="no" height="150" frameborder="0" allowtransparency="true"-->
<!--            src="https://i.tianqi.com?c=code&id=21&icon=1&site=12"></iframe>-->
          <Weather />
        </div>
      </el-col>
      <el-col :xs="24" :sm="24" :md="18" :lg="18" class="home-gutter">
        <!-- Module 3 -->
        <div class="module-3">
          <div class="module-item" v-for="item in module1" :key="item.key" :title="item.scope">
            <!-- <router-link to="/sy/index"> -->
            <div class="module-item-t">
              <div class="module-item-t-l">
                <div class="name">{{ item.name }}</div>
                <span v-if="item.data">{{ item.data.total }}</span>
                <small v-else class="metric-state">{{ item.message }}</small>
              </div>
              <img :src="item.img" class="module-item-t-r" />
            </div>
            <!-- </router-link> -->

            <div class="module-item-border"></div>
            <div class="module-item-data">
              <span class="data-label" :title="labels.period">{{ labels.change }}</span>
              <span :class="item.change.direction ? 'data-' + item.change.direction : 'data-equal'">
                {{ item.change.text }}
              </span>
            </div>
          </div>
        </div>
        <el-row :gutter="16">
          <el-col :xs="24" :sm="24" :md="12" :lg="12">
            <div class="module-9 border-item">
              <div class="border-item-head">
                <span class="head-title">{{ td('sys.dashboard.apiCallTrend') }}</span>
                <!-- <el-link type="primary" :underline="false">See more </el-link> -->
              </div>
              <div class="border-item-body">
                <div v-if="snapshot?.calls.state === 'ok'" class="chart-container" ref="module5ChartRef"></div>
                <div v-else class="chart-message">{{ stateText(snapshot?.calls) }}</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="24" :sm="24" :md="12" :lg="12">
            <div class="module-8 border-item">
              <div class="border-item-head">
                <span class="head-title" :title="labels.scope">{{ labels.governance }}</span>
                <!-- <el-link type="primary" :underline="false">See more </el-link> -->
              </div>
              <div class="border-item-body">
                <div v-if="hasGovernance" class="chart-container" ref="module8ChartRef"></div>
                <div v-else class="chart-message">{{ stateText(snapshot?.nodes) }}</div>
              </div>
            </div>
          </el-col>
        </el-row>
      </el-col>
      <el-col :xs="24" :sm="24" :md="6" :lg="6" class="home-gutter">
        <div class="border-item module-6 home-gutter">
          <div class="border-item-head">
            <span class="head-title">{{ td('sys.dashboard.newsNotice') }}</span>
            <el-link type="primary" :underline="false" @click="goxinwen('list')">{{ td('sys.dashboard.viewMore') }}
            </el-link>
          </div>
          <div class="border-item-body">
            <el-empty v-if="module6 && !module6.length" :image-size="60" :description="td('common.noMessage')" />
            <div class="module-item" v-for="(item, index) in module6" :key="index" @click="goxinwen(item)">
              <dict-tag :options="sys_notice_type" :value="item.noticeType" />
              <div class="value" :title="item.noticeTitle">
                {{ item.noticeTitle }}
              </div>
              <div class="time">
                {{ timeAgo(item.createTime) }}
              </div>
            </div>
          </div>
        </div>
        <div class="border-item module-7">
          <div class="news">
            <div class="border-item">
              <div class="border-item-head">
                <span class="head-title">{{ td('sys.dashboard.quickEntry') }}</span>
                <router-link to="/"> </router-link>
              </div>
              <div class="border-item-body" style="padding: 0; display: flex;">
                <div class="all-entrance">
                  <div class="entrance-item" v-for="item in entranceList" :key="item.name" v-hasPermi="item.perm"
                    @click="routeTo(item.path, item.query)">
                    <div class="image">
                      <div class="icon-background" :class="item.color">
                        <img :src="item.icon" class="module-item-t-r" />
                      </div>
                    </div>
                    <div class="name">{{ item.name }}</div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </el-col>
      <el-col :xs="24" :sm="24" :md="24" :lg="24">
        <div class="module-10 border-item">
          <div class="border-item-head">
            <span class="head-title" :title="labels.monitoring">{{ td('sys.dashboard.monitorStatus') }} ⓘ</span>
            <div class="dashboard-update">
              <span v-if="snapshot">{{ labels.updated }} {{ snapshot.updatedAt.replace('T', ' ') }} (UTC+8)</span>
              <el-button link type="primary" :loading="phase === 'loading'" @click="refreshDashboard">
                {{ snapshot ? labels.refresh : labels.retry }}
              </el-button>
            </div>
          </div>
          <div class="cards">
            <div v-for="item in statusList" :key="item.key" :title="labels.monitoring" class="card">
              <div class="icon-title">
                <img :src="item.icon" class="module-item-t-r" />
                <div class="title-text">{{ item.name }}</div>
              </div>
              <div v-if="item.data" class="stats">
                <div class="stat-box normal-box">
                  <div class="num">{{ item.data.positive }}</div>
                  <div class="label">{{ item.key === 'database' ? labels.enabled : labels.success }}</div>
                </div>
                <div class="stat-box abnormal-box">
                  <div class="num">{{ item.data.negative }}</div>
                  <div class="label">{{ item.key === 'database' ? labels.disabled : labels.failure }}</div>
                </div>
              </div>
              <small v-else class="metric-state">{{ item.message }}</small>
              <small v-if="Number(item.data?.unknown)">{{ labels.unknown }} {{ item.data.unknown }}</small>
            </div>
          </div>
        </div>
      </el-col>
    </el-row>
  </div>
</template>

<script setup name="Index">
import useUserStore from "@/store/system/user";
import { listNotice } from "@/api/system/system/notice.js";
import useAppStore from "@/store/system/app";
import * as echarts from "echarts";
import { timeAgo } from "@/utils/time";
import { loginOut } from "@/api/system/sso-auth.js";
import useDefaultLang from "@/composables/useDefaultLang";
import Weather from '@/components/Weather/index.vue';

import { useTimeGreeting } from '@/composables/useTimeGreeting'
const { greeting, message } = useTimeGreeting()
const { td, locale } = useDefaultLang();

import { getDashboard } from '@/api/system/home'
import { dailyValues, weeklyChange } from './dashboard/metrics'
import zh from '@/locales/zh-CN/team/dashboard'
import en from '@/locales/en-US/team/dashboard'
import ja from '@/locales/ja-JP/team/dashboard'

const labels = computed(() => ({ 'zh-CN': zh, 'en-US': en, 'ja-JP': ja }[locale.value] || zh))
const snapshot = ref(null)
const phase = ref('loading')
const hasGovernance = computed(() => snapshot.value?.calls.state === 'ok' || snapshot.value?.nodes.state === 'ok')
let revision = 0

function stateText(metric) {
  return labels.value[metric?.state || phase.value] || labels.value.unavailable
}

async function refreshDashboard() {
  const requestId = ++revision
  snapshot.value = null
  phase.value = 'loading'
  try {
    const { data } = await getDashboard(userStore.projectId || undefined, userStore.projectCode || undefined)
    if (requestId !== revision) return
    if (!data?.totals || !data.monitors || !data.calls || !data.nodes || data.dates?.length !== 7) {
      throw new Error('Invalid dashboard response')
    }
    snapshot.value = data
    phase.value = 'ready'
  } catch {
    if (requestId === revision) phase.value = navigator.onLine ? 'unavailable' : 'offline'
  }
}

function offline() {
  revision++
  snapshot.value = null
  phase.value = 'offline'
}

// eslint-disable-next-line no-unused-vars
import {
  computed,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
  getCurrentInstance,
} from "vue";
import {
  Folder,
  Files,
  Operation,
  Timer,
  Collection,
  DataLine,
  Tickets,
} from "@element-plus/icons-vue";

let { proxy } = getCurrentInstance();
const { sys_notice_type } = proxy.useDict("sys_notice_type");
import { useRouter } from "vue-router";

const router = useRouter();
function routeTo(path, query) {
  return router.push({ path, query })
}

const getAssetsFile = (url) => {
  return new URL(`../../assets/images/system/index/${url}`, import.meta.url)
    .href;
};

const carousel = ref(null);

const prevSlide = () => {
  carousel.value.prev();
};
const statusList = computed(() => [
  ['database', 'database', 'icon-db.svg'],
  ['batch', 'batchCollection', 'icon-batch.svg'],
  ['job', 'taskOrchestration', 'icon-task.svg'],
  ['realtime', 'realtimeCollection', 'icon-realtime.svg'],
  ['api', null, 'icon-api-one.svg'],
  ['development', 'dataDevelopment', 'icon-dev.svg'],
].map(([key, title, icon]) => {
  const metric = snapshot.value?.monitors[key]
  return {
    key, icon: getAssetsFile(icon), name: title ? td('sys.dashboard.' + title) : labels.value.calls,
    data: metric?.data, message: stateText(metric)
  }
}))

const nextSlide = () => {
  carousel.value.next();
};

const nickName = computed(() => {
    const name = userStore.nickName;
    const userId = userStore.id;
    if (userId === 1) {
        return td('common.texts.superAdmin');
    }
    return name;
});

const chartIntances = [];
// eslint-disable-next-line no-unused-vars
const appStore = useAppStore();
const userStore = useUserStore();
const module1 = computed(() => [
  ['integration', 'dataIntegrationTask', 'img-one.png'],
  ['development', 'dataDevTask', 'img-two.png'],
  ['job', 'dataJobTask', 'img-three.png'],
  ['asset', 'dataAsset', 'img-four.png'],
  ['api', 'apiService', 'img-five.png'],
].map(([key, title, image]) => {
  const metric = snapshot.value?.totals[key]
  return {
    key, name: td('sys.dashboard.' + title), img: getAssetsFile(image),
    scope: ['asset', 'api'].includes(key) ? labels.value.global : labels.value.project,
    data: metric?.data, message: stateText(metric), change: weeklyChange(metric?.data, labels.value)
  }
}))

const entranceList = computed(() => [
  {
    key: 'database',
    name: td('sys.dashboard.dataConnection'),
    path: "/da/datasource",
    query: { type: "0" },
    perm: ["da:dataSource:list"],
    color: "color-primary",
    icon: getAssetsFile("img-connect.png"),
  },
  {
    key: 'asset',
    name: td('sys.dashboard.assetMap'),
    path: "/da/asset",
    query: {},
    perm: ["da:asset:list"],
    color: "color-pale-blue",
    icon: getAssetsFile("img-map.png"),
  },
  {
    key: 'integration',
    name: td('sys.dashboard.dataIntegration'),
    path: "/dpp/task/integratioTask",
    query: {},
    perm: ["dpp:integratioTask:list"],
    color: "color-orange",
    icon: getAssetsFile("img-integration.png"),
  },
  {
    key: 'development',
    name: td('sys.dashboard.dataDevelopment'),
    path: "/dpp/task/developTask",
    query: {},
    perm: ["dpp:developTask:list"],
    icon: getAssetsFile("img-develop.png"),
  },
  {
    key: 'api',
    name: td('sys.dashboard.apiManagement'),
    path: "/ds/api",
    query: {},
    perm: ["ds:api:list"],
    color: "color-pale-blue",
    icon: getAssetsFile("img-api.png"),
  },
].filter(item => {
  const metric = item.key === 'database' ? snapshot.value?.monitors.database : snapshot.value?.totals[item.key]
  return metric?.state !== 'denied' && router.getRoutes().some(route => route.path === item.path)
    && (!['integration', 'development'].includes(item.key) || Boolean(metric))
}))

//News jump
function goxinwen(row) {
  if (row == "list") {
    proxy.$router.push("/sys/notice");
  } else {
    proxy.$router.push({ path: "/sys/system/notice/detail", query: { id: row.noticeId } });
  }
}

function goprofile() {
  proxy.$router.push("/user/profile"); // internal page path
}
//Get Chicken Soup for the Soul content
const xljtcont = ref("");
function getxljtcont() {
  let num = Math.floor(Math.random() * 9);
  let xljtlist = [
    { value: td('sys.dashboard.quote1') },
    { value: td('sys.dashboard.quote2') },
    { value: td('sys.dashboard.quote3') },
    { value: td('sys.dashboard.quote4') },
    { value: td('sys.dashboard.quote5') },
    { value: td('sys.dashboard.quote6') },
    { value: td('sys.dashboard.quote7') },
    { value: td('sys.dashboard.quote8') },
    { value: td('sys.dashboard.quote9') },
    { value: td('sys.dashboard.quote10') },
    { value: td('sys.dashboard.quote11') },
    { value: td('sys.dashboard.quote12') },
    { value: td('sys.dashboard.quote13') },
    { value: td('sys.dashboard.quote14') },
    { value: td('sys.dashboard.quote15') },
  ];
  xljtcont.value = xljtlist[num].value;
}

const module4ChartRef = ref(null);
function initModule4() {
  const intance = echarts.init(module4ChartRef.value, "macarons");
  let m2R2Data = [
    // {
    //     value: 335,
    //     legendname: 'Type 06',
    //     name: 'Type 06 335'
    //     // itemStyle: { color: '#fca4bb' }
    // },
    // {
    //     value: 335,
    //     legendname: 'Type 07',
    //     name: 'Type 07 335'
    //     // itemStyle: { color: '#f59a8f' }
    // },
    {
      value: 130,
      legendname: td('sys.dashboard.chart.type08'),
      name: td('sys.dashboard.chart.type08'),
      // itemStyle: { color: '#fdb301' }
    },
    {
      value: 150,
      legendname: td('sys.dashboard.chart.type09'),
      name: td('sys.dashboard.chart.type09'),
      // itemStyle: { color: '#57e7ec' }
    },
    {
      value: 100,
      legendname: td('sys.dashboard.chart.type10'),
      name: td('sys.dashboard.chart.type10'),
      // itemStyle: { color: '#cf9ef1' }
    },
    {
      value: 190,
      legendname: td('sys.dashboard.chart.type11'),
      name: td('sys.dashboard.chart.type11'),
      // itemStyle: { color: '#57e7ec' }
    },
    {
      value: 200,
      legendname: td('sys.dashboard.chart.type12'),
      name: td('sys.dashboard.chart.type12'),
      // itemStyle: { color: '#cf9ef1' }
    },
  ];

  let option = {
    title: [
      // {
      //     text: 'Title',
      //     textStyle: {
      //         fontSize: 16,
      //         color: 'black'
      //     },
      //     left: '2%'
      // },
      {
        text: "100%",
        // subtext: 12312 + 'piece',
        textStyle: {
          fontSize: 30,
          color: "rgba(0,0,0,0.65)",
          fontFamily: "Sharp",
        },
        // subtextStyle: {
        //     fontSize: 20,
        //     color: 'black'
        // },
        textAlign: "center",
        x: "34.5%",
        y: "43%",
      },
    ],
    tooltip: {
      trigger: "item",
      formatter: function (parms) {
        let str =
          parms.seriesName +
          "</br>" +
          parms.marker +
          "" +
          parms.data.legendname +
          "</br>" +
          td('common.quantity') + "：" +
          parms.data.value +
          "</br>" +
          td('common.proportion') + "：" +
          parms.percent +
          "%";
        return str;
      },
    },
    legend: {
      type: "scroll",
      orient: "vertical",
      left: "75%",
      align: "left",
      top: "10%",
      // top: 'middle',
      itemWidth: 8, // Set the width of the legend items
      itemHeight: 8, // Set the height of the legend item
      icon: "circle", // Set the legend icon to be circular
      // textStyle: {
      //     color: '#8C8C8C',
      //     fontSize: 14,
      //     lineHeight: 20 // Set the line height to ensure the text is vertically centered
      // },

      formatter: function (name) {
        // Find the corresponding item and calculate the percentage
        console.log(name, "============name");
        let total = 770;
        let item = m2R2Data.find((item) => item.name === name);
        // eslint-disable-next-line no-unused-vars
        let percent = item
          ? ((item.value / total) * 100).toFixed(2) + "%"
          : "0%";
        // return `${name} | ${percent} ${item.value}`; // Custom legend display
        // Customize colors using HTML syntax
        let arr = [
          "{a|" + name + "}",
          // '{b|' + '|   ' + percent + '}',
          // '{c|' + item.value + '}'
        ];
        return arr.join("  ");
        // return `${name}: <span style="color: red;">${percent}</span> (<span style="color: blue;">${percent}</span>)`;
      },
      textStyle: {
        lineHeight: 25, // Set line height to ensure text is vertically centered

        // add
        padding: [0, 0, 0, 0],
        rich: {
          a: {
            fontSize: 14,
            width: 46,
          },
          b: {
            fontSize: 14,
            width: 70,
            color: "#888888",
          },
          c: {
            fontSize: 14,
            color: "rgba(0,0,0,0.65)",
          },
        },
      },
      // height:250
    },
    series: [
      {
        name: td('sys.dashboard.chart.title'),
        type: "pie",
        center: ["35%", "50%"],
        radius: ["35%", "55%"],
        clockwise: false, //Whether the slices of the pie chart are arranged clockwise
        avoidLabelOverlap: false,
        // label: {
        //     normal: {
        //         // show: true,
        //         // position: 'outter',
        //         formatter: function (parms) {
        //             return parms.data.value;
        //         }
        //     }
        // },
        label: {
          formatter: "{d}%", // Show the name and proportion of each part
          position: "outside", // label position
        },
        itemStyle: {
          normal: {
            color: function (params) {
              let colorList = [
                {
                  c1: "#1E60FB",
                  c2: "#5D8EFE",
                },
                {
                  c1: "#6CD8D0",
                  c2: "#1DC7B5",
                },
                {
                  c1: "#F9D370",
                  c2: "#F7BD26",
                },
                {
                  c1: "#B28AE9",
                  c2: "#9358E3",
                },
                {
                  c1: "#EA7283",
                  c2: "#F53D57",
                },
              ];
              return new echarts.graphic.LinearGradient(1, 0, 0, 0, [
                {
                  //The first four parameters of the color gradient function represent the four positions respectively: left, bottom, right, and top.
                  offset: 0,
                  color: colorList[params.dataIndex].c1,
                },
                {
                  offset: 1,
                  color: colorList[params.dataIndex].c2,
                },
              ]);
            },
          },
        },
        data: m2R2Data,
      },
    ],
  };
  intance.setOption(option);
  chartIntances.push(intance);
  //  // Automatically update the chart size when the window size changes
  // window.addEventListener('resize', function() {
  //     intance.resize();
  // });
}
// Authentication mode
const authType = import.meta.env.VITE_APP_AUTH_TYPE;
function logout() {
  ElMessageBox.confirm(td('sys.dashboard.confirmLogout'), td('common.message.prompt'), {
    confirmButtonText: td('common.button.confirm'),
    cancelButtonText: td('common.button.cancel'),
    type: 'warning'
  })
    .then(() => {
      userStore.logOut().then(() => {
        if (authType === 'sso') {
          // Exit the login status of the Unified Certification Center
          loginOut(userStore.userId).then(() => {
            location.href = '/index';
          });
        } else {
          location.href = '/index';
        }
      });
    })
    .catch(() => { });
}
const module5ChartRef = ref(null);
function initModule5() {
  const intance = echarts.init(module5ChartRef.value, "macarons");
  intance.setOption({
    tooltip: { trigger: 'axis' },
    grid: {
      top: "20%",
      bottom: 40,
      right: "4%",
    },
    legend: {
      show: false,
      itemGap: 50,
      icon: "circle",
      itemWidth: 8,
      itemHeight: 8,
      right: "5%",
      top: "0%",
      textStyle: {
        color: "rgba(0,0,0,0.65)",
        fontSize: 14,
        lineHeight: 30,
        fontFamily: "PingFangSC, PingFang SC",
      },
    },
    xAxis: {
      type: "category",
      data: snapshot.value.dates.map(date => date.slice(5)),
      axisTick: {
        show: false,
      },
      axisLine: {
        show: true,
        lineStyle: {
          color: "rgba(0,0,0,0.15)",
          width: 1,
          type: "solid",
        },
      },
      axisLabel: {
        margin: 14,
        fontSize: 12,
        color: "rgba(0,0,0,0.65)",
        fontFamily: "PingFangSC, PingFang SC",
      },
    },
    yAxis: {
      type: "value",
      minInterval: 1,
      name: `${td('home.echart.unit')}: ${td('home.echart.times')}`,
      nameLocation: "end",
      nameTextStyle: {
        color: "rgba(0,0,0,0.85)",
        fontSize: 14,
        padding: [0, 0, 10, -20],
        fontFamily: "PingFangSC, PingFang SC",
      },
    },
    series: [
      {
        type: "bar",
        name: td('sys.dashboard.chart.callCount'),
        barWidth: 20,
        itemStyle: {
          borderRadius: [2, 2, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            {
              offset: 0,
              color: "#5D8EFE",
            },
            {
              offset: 1,
              color: "#1E60FB",
            },
          ]),
        },
        data: dailyValues(snapshot.value.dates, snapshot.value.calls, 'calls'),
      },
    ],
  });
  chartIntances.push(intance);
}

const module6 = ref(null);

function initModule6() {
  let query = {
    pageNum: 1,
    pageSize: 5,
    orderByColumn: "createTime",
    isAsc: "descending",
  };
  listNotice(query).then((response) => {
    module6.value = [...(response.rows || [])].sort(
      (a, b) => new Date(b.createTime).getTime() - new Date(a.createTime).getTime()
    );
  });
}

const module8ChartRef = ref(null);

function initModule8() {
  const chart = echarts.init(module8ChartRef.value, "macarons")
  const { dates, calls, nodes } = snapshot.value
  const text = labels.value
  const series = [
    [nodes, 'outputs', text.outputs, '#427afd', 0],
    [nodes, 'cleanings', text.cleanings, '#fa7f6f', 0],
    [calls, 'sharedRows', text.shared, '#40babe', 1],
  ].filter(([metric]) => metric.state === 'ok').map(([metric, field, name, color, yAxisIndex]) => ({
    name, type: 'line', yAxisIndex, color, symbolSize: 7,
    data: dailyValues(dates, metric, field),
    areaStyle: { opacity: 0.06 }
  }))
  chart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { type: 'scroll', top: 8, icon: 'circle' },
    grid: { top: 66, bottom: 24, left: 15, right: 15, containLabel: true },
    xAxis: { type: 'category', data: dates.map(date => date.slice(5)) },
    yAxis: [
      { type: 'value', name: text.runs, minInterval: 1, show: nodes.state === 'ok' },
      { type: 'value', name: text.rows, minInterval: 1, show: calls.state === 'ok', splitLine: { show: false } },
    ],
    series
  })
  chartIntances.push(chart)
}

function chartIntancesResize() {
  chartIntances.forEach(chart => chart.resize())
}

function disposeCharts() {
  chartIntances.splice(0).forEach(chart => chart.dispose())
}

watch([snapshot, locale], () => {
  disposeCharts()
  if (module5ChartRef.value && snapshot.value?.calls.state === 'ok') initModule5()
  if (module8ChartRef.value && hasGovernance.value) initModule8()
}, { flush: 'post' })

watch(() => [userStore.id, userStore.projectId, userStore.projectCode], refreshDashboard, { immediate: true })

onBeforeUnmount(() => {
  revision++
  window.removeEventListener('resize', chartIntancesResize)
  window.removeEventListener('online', refreshDashboard)
  window.removeEventListener('offline', offline)
  proxy.$bus.off('getsidebarStatus', chartIntancesResize)
  disposeCharts()
})

onMounted(() => {
  initModule6()
  getxljtcont()
  window.addEventListener('resize', chartIntancesResize)
  window.addEventListener('online', refreshDashboard)
  window.addEventListener('offline', offline)
  proxy.$bus.on('getsidebarStatus', chartIntancesResize)
})
</script>

<style scoped lang="scss">
.chart-message, .metric-state, .dashboard-update {
  color: #697386;
  font-size: 13px;
  font-family: inherit;
}
.chart-message {
  display: grid;
  height: 100%;
  place-items: center;
}
.dashboard-update {
  display: flex;
  gap: 12px;
  align-items: center;
}
.module-10 .cards .card .stats .stat-box {
  padding: 15px 4px;
  .label { width: auto; }
}
.module-10 .card .metric-state { margin: auto; }
.module-3 .module-item .module-item-data {
  gap: 4px;
  font-size: 12px;
}
.module-3 .module-item .module-item-data .data-label {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.home-gutter {
  position: relative;

  .monitor-status {
    padding: 20px;

    .status-row {
      margin-bottom: -20px; // Offset the effect of the last line of gutter

      .el-col {
        margin-bottom: 20px;
      }
    }

    .status-card {
      border-radius: 2px;
      min-height: 50px;
      display: flex;
      flex-direction: column;

      .card-body {
        display: flex;
        align-items: center;
        height: 100%;
        gap: 16px;

        @media (max-width: 768px) {
          flex-direction: column;
          align-items: stretch;
          gap: 12px;
        }
      }

      .left-info {
        background-color: #eaf3fe;
        flex: 0 0 30%;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        padding: 10px 0;
        min-height: 80px;

        @media (max-width: 768px) {
          flex: none;
          width: 100%;
          padding: 16px 0;
          min-height: 40px;
        }

        .icon {
          color: #409eff;
          margin-bottom: 6px;
        }

        .name {
          font-size: 13px;
          font-weight: bold;
          color: #303133;
          text-align: center;
        }
      }

      .divider {
        width: 1px;
        background-color: #8fc7ff;
        margin: 0 20px;
        align-self: stretch;

        @media (max-width: 768px) {
          width: 100%;
          height: 1px;
          margin: 0;
        }
      }

      .right-status {
        flex: 1;
        display: flex;
        flex-direction: column;
        gap: 20px;

        @media (max-width: 768px) {
          flex: none;
          width: 100%;
          flex-direction: row;
          justify-content: space-around;
          gap: 12px;
        }

        .status-line {
          display: flex;
          align-items: center;

          .count {
            width: 40px;
            height: 18px;
            font-size: 12px;
            font-weight: bold;
            line-height: 18px;
            text-align: center;
            color: #fff;
            margin-right: 6px;

            &.normal {
              background-color: #2ad14d;
            }

            &.error {
              background-color: #fd0201;
            }
          }

          .label {
            font-size: 13px;
            font-weight: bold;
            color: #5a5e66;
            text-align: center;
          }
        }
      }
    }
  }

  .news {
    height: 245px;

    .border-item-body {
      display: block;
    }

    .toAll {
      font-family: PingFangSC-Regular;
      font-size: 14px;
      color: #262626;
      font-weight: 400;

      &:hover {
        color: #0f62ff;
      }
    }

    .all-entrance {
        width: 100%;
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      .entrance-item {
        padding: 10px;
        text-align: center;

        .name {
          margin-top: 5px;
          font-family: PingFangSC, PingFang SC;
          font-weight: 400;
          font-size: 14px;
          color: rgba(0, 0, 0, 0.85);
          font-style: normal;
          line-height: 16px;
        }

        .image {
          height: 44px;
          display: flex;
          justify-content: center;

          // Icon rounded square background
          .icon-background {
            width: 40px;
            height: 40px;
            border-radius: 6px;
            position: relative;
          }

          // icon
          .icon {
            display: flex;
            justify-content: center;
            align-items: center;
            font-size: 24px;
            color: #fff;
            line-height: 40px;
          }

          // Background color: main color
          .color-primary {
            background-image: linear-gradient(to bottom right,
                #2162fc 30%,
                #4f84fd 80%);
          }

          // Background color: orange
          .color-orange {
            background-image: linear-gradient(to bottom right,
                #f59040 30%,
                #f9bd77 90%);
          }

          // Background color: light blue
          .color-pale-blue {
            background-image: linear-gradient(to bottom right,
                #348bf2 10%,
                #63abff 60%);
          }

          // Background color: pink
          .color-pink {
            background-image: linear-gradient(to bottom right,
                #fb6594 20%,
                #fc92bb 80%);
          }
        }
      }
    }
  }
}

.work-time-div {
  width: 85%;
  height: 99%;
  position: absolute;
  /* top: 20px; */
  right: 20px;
  background-color: #ffffff;
  /* color: white; */
  /* font-size: 18px; */
  /* font-weight: bold; */
  /* padding: 30px 30px; */
  border-radius: 2px;
  text-align: center;
  /* cursor: pointer; */
  /* box-shadow: 0 4px 8px rgba(0, 0, 0, 0.2); */
  /* transition: transform 0.3s, box-shadow 0.3s;
          }

          .work-time-div:hover {
              /*transform: scale(1.05);*/
  /*box-shadow: 0 6px 12px rgba(0, 0, 0, 0.3);*/
}

.work-time-div:active {
  transform: scale(1);
}

.stagingIndex {
  min-width: 1290px;
  max-width: 100%;
  // width: 100%;
  height: 100%;
  // padding: 24px;
  background: #f0f2f5;

  ::v-deep .el-carousel {
    height: 100%;

    .el-carousel__container {
      height: 100%;
    }

    .el-carousel__arrow--left {
      display: none;
    }

    .el-carousel__arrow--right {
      display: none;
    }
  }
}

.module-4,
.module-5,
.module-8,
.module-9 {
  height: 350px !important;
}

.module-10 {
  height: 254px !important;

  .monitor-status {
    padding: 10px 20px;
  }

  .title {
    border-left: 3px solid #409eff;
    padding-left: 8px;
    margin-bottom: 12px;
    color: #409eff;
    font-weight: 600;
    font-size: 16px;
  }

  .cards {
    display: flex;
    // flex-wrap: wrap;
    flex-wrap: nowrap;
    gap: 16px;
    padding: 16px;
  }

  .card {
    flex: 1;
    min-width: 220px;
    max-width: calc(25% - 13px);
    height: 170px;
    box-sizing: border-box;
    background: #fff;
    border-radius: 2px;
    border: 1px solid rgba(0, 0, 0, 0.06);
    padding: 16px;
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    align-items: center;

    .icon-title {
      display: flex;
      align-items: center;
      justify-content: center;
      background: rgba(29, 96, 251, 0.04);
      border-radius: 2px;
      padding: 4px 8px;
      gap: 10px;
      width: 100%;
      height: 40px;

      .icon {
        width: 30px;
        height: 30px;
        display: flex;
        align-items: center;
        justify-content: center;
      }

      .title-text {
        font-size: 14px;
        font-weight: 600;
        white-space: nowrap;
        font-family: REEJI-HongGuangGB, REEJI-HongGuangGB;
        font-weight: bold;
        color: #2666fb;
      }
    }

    .stats {
      display: flex;
      gap: 15px;
      justify-content: center;
      width: 100%;
      box-sizing: border-box;

      .stat-box {
        flex: 1;
        height: 82px;
        border: 1px solid rgba(0, 0, 0, 0.04);
        padding: 15px 30px;
        display: flex;
        flex-direction: column;
        align-items: center;
        border-radius: 2px;
        background: #fff;

        .num {
          font-size: 20px;
          font-weight: 500;
          margin-bottom: 5px;
          line-height: 1;
          font-family: YouSheBiaoTiHei;
          font-size: 24px;
          color: #40cfc1;
        }

        .label {
          font-family: PingFangSC, PingFang SC;
          font-weight: 500;
          font-size: 14px;
          width: 28px;
          color: rgba(0, 0, 0, 0.45);
        }
      }

      .normal-box .num {
        color: #3dc47f;
      }

      .abnormal-box .num {
        color: #f8b34a;
      }
    }
  }
}

.module-6,
.module-7 {
  height: 250px !important;
  //   box-shadow: 1px 1px 3px rgba(0, 0, 0, 0.2);
}

.module-report {
  margin-bottom: 15px;
  height: 60px !important;
}

.module-report .report-button {
  width: 100%;
  height: 60px;
  font-size: 22px;
  border-radius: 2px;
}

.home-gutter {
  margin-bottom: 15px;
}

.userInfo {
  height: 150px;
  padding: 35px 60px 0 32px;
  border-radius: 2px;
  justify-content: space-between;
  align-items: center;
  background: url(@/assets/images/common/bg-content.png) no-repeat center;
  background-size: 100% 100%;
  //   box-shadow: 1px 1px 3px rgba(0, 0, 0, 0.2);
}

.userInfo .menu {
  margin-bottom: 16px;
}

.userInfo .menu .el-breadcrumb__inner.is-link {
  font-family: PingFang SC;
  font-size: 14px;
  color: #888888;
  line-height: 22px;
  font-weight: 400;
}

.userInfo .menu .el-breadcrumb__inner {
  font-family: PingFang SC;
  font-size: 14px;
  color: rgba(0, 0, 0, 0.65);
  text-align: left;
  line-height: 22px;
  font-weight: 400;
}

.userInfo .menu .el-breadcrumb__separator {
  font-size: 14px;
  color: #888888;
}

.userInfo .info-main {
  min-width: 100%;
  display: flex;
  position: relative;
  flex-shrink: 0;
}

.userInfo .info-main .avatar {
  width: 72px;
  height: 72px;
  margin-right: 24px;
  border-radius: 50%;
  border-radius: 50%;
  // border: 3px solid #fff;
  object-fit: cover;
  // box-shadow: 0 0 4px rgba(0, 0, 0, 0.1); /* Optional, add some shadow to enhance the layering */
}

.userInfo .info-main .info-con {
  height: 72px;
  display: flex;
  flex-direction: column;
  justify-content: space-around;
}

.userInfo .info-main .info-con .info-con-name {
  font-family: PingFang SC;
  font-size: 20px;
  color: rgba(0, 0, 0, 0.85);
  line-height: 28px;
  font-weight: 600;
}

.userInfo .info-main .info-con .info-con-desc {
  font-family: PingFang SC;
  font-size: 14px;
  color: #888888;
  line-height: 22px;
  font-weight: 400;
}

.userInfo .info-main .info-btns {
  position: absolute;
  top: 18px;
  right: 0;
  font-family: PingFang SC;
  font-size: 14px;
  font-weight: 500;
}

.userInfo .info-main .info-btns .info-btn {
  width: 100px;
  height: 40px;
  border-radius: 4px !important;
  border: none !important;
}

.userInfo .info-main .info-btns .info-btn-dft {
  font-family: PingFangSC, PingFang SC !important;
  font-weight: 500 !important;
  height: 40px;
  border-radius: 2px !important;
  margin-left: 20px;
}

.userInfo .info-main .info-btns .info-btn-dfts {

  &:hover,
  &:focus,
  &:active {
    color: #135afb !important;
    border-color: #135afb !important;
    background-color: transparent !important;
    box-shadow: none !important;
  }
}

.module-2 {
  height: 150px;
  // background-color: #fff;
  border-radius: 2px;
  text-align: center;
  //   box-shadow: 1px 1px 3px rgba(0, 0, 0, 0.2);

  img {
    height: 100%;
  }
}

.module-2 #mobile12 .wtleft {
  width: 30%;
}

.module-3 {
  display: flex;

  justify-content: space-between;
  height: 150px;
  margin-bottom: 15px;
}

.module-3 .module-item {
  // width: 18.3%;
  // min-width: 185px;
  flex: 1;
  height: 100%;
  border-radius: 2px;
  padding: 22px 24px;
  background: #fff;
  margin-right: 15px;
  //   box-shadow: 1px 1px 3px rgba(0, 0, 0, 0.2);
}

.module-3 .module-item:last-of-type {
  margin-right: 0px;
}

.module-3 .module-item .module-item-t {
  display: flex;

  align-items: flex-end;

  justify-content: space-between;
}

.module-3 .module-item .module-item-t .module-item-t-l {
  font-family: PingFang SC;
  font-size: 14px;
  color: #888888;
  line-height: 22px;
  font-weight: 400;
}

.module-3 .module-item .module-item-t .module-item-t-l .name {
  margin-bottom: 10px;
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  font-family: PingFangSC, PingFang SC;
  font-weight: 400;
  font-size: 14px;
  color: rgba(0, 0, 0, 0.45);
  line-height: 22px;
  text-align: left;
  font-style: normal;
}

.module-3 .module-item .module-item-t .module-item-t-l span {
  // font-family: Sharp;
  // font-size: 30px;
  color: #000;
  font-family: YouSheBiaoTiHei;
  font-size: 36px;
  color: rgba(0, 0, 0, 0.85);
}

.module-3 .module-item .module-item-t .module-item-t-r {
  width: 48px;
  height: 48px;
}

.module-3 .module-item .module-item-border {
  height: 1px;
  background: #e2e2e2;
  margin: 20px 0 14px;
}

.module-3 .module-item .module-item-data {
  display: flex;
  align-items: center;
  color: rgba(0, 0, 0, 0.65);
  font-size: 14px;

  .data-label {
    font-family: PingFangSC, PingFang SC;
    font-weight: 400;
    color: rgba(0, 0, 0, 0.65);
  }
}

.module-3 .module-item .module-item-data .data-up {
  font-size: 14px;
  margin-left: 8;
  margin-right: 4;
  // color: #000;
  color: rgba(0, 0, 0, 0.85);
  position: relative;
}

.module-3 .module-item .module-item-data .data-up:after {
  content: "";
  position: absolute;
  top: -1px;
  right: -20px;
  width: 0;
  height: 12px;
  border: 6px solid #f5222d;
  border-color: transparent transparent #f5222d transparent;
}

.module-3 .module-item .module-item-data .data-down {
  color: rgba(0, 0, 0, 0.85);
  font-size: 14px;
  margin-left: 8;
  margin-right: 10;
  position: relative;
}

.module-3 .module-item .module-item-data .data-down:after {
  content: "";
  position: absolute;
  top: 5px;
  right: -20px;
  width: 0;
  height: 12px;
  border: 6px solid #f5222d;
  border-color: #60f522 transparent transparent transparent;
}

.module-3 .module-item .module-item-data .data-equal {
  font-size: 14px;
  margin: 0 10px;
  color: #000;
  position: relative;
}

.border-item {
  width: 100%;
  height: 100%;
  background: #fff;
  border-radius: 2px;
}

.border-item .border-item-head {
  height: 50px;
  padding: 0 20px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid #e8e8e8;

  :deep(.el-link__inner) {
    color: rgba(0, 0, 0, 0.85) !important;
    font-family: PingFangSC, PingFang SC;
    font-weight: 400;
    font-size: 14px;
  }
}

.border-item .border-item-head .head-title {
  font-size: 16px;
  color: var(--el-color-primary);
  display: flex;
  align-items: center;
  font-family: PingFangSC, PingFang SC;
  font-weight: 500;
}

.border-item .border-item-head .head-title-seach {
  cursor: pointer;
  font-size: 14px;
  color: #0f62ff;
  line-height: 0px;
  font-style: normal;
}

.border-item .border-item-head .head-title:before {
  display: inline-block;
  content: "";
  width: 3px;
  height: 20px;
  border-radius: 2px 2px 2px 2px;
  background: var(--el-color-primary);
  margin-right: 10px;
}

.border-item .border-item-body {
  height: calc(100% - 50px);
  position: relative;
}

.border-item .border-item-body .chart-container {
  height: 100%;
}

.border-item .border-item-body .border-item-order {
  display: flex;
  justify-content: space-between;
  padding: 12px 20px 0 20px;
  font-size: 14px;
  color: rgba(0, 0, 0, 0.65);
  line-height: 22px;
  font-weight: 400;
}

.border-item .border-item-body .border-item-order .name-span {
  width: 225px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  cursor: pointer;
}

.border-item .border-item-body .border-item-order .name-span:hover {
  color: #2666fb;
}

.border-item .border-item-body .border-item-order .time-span {
  margin-left: 20px;
  width: 60px;
  min-width: 60px;
  height: 22px;
  font-size: 14px;
  color: #888888;
  line-height: 22px;
}

.border-item .border-item-body .border-item-order .top {
  width: 50px;
  height: 22px;
  background: rgba(255, 0, 25, 0.06);
  border-radius: 2px;
  color: #ff0019;
}

.border-item .border-item-body .border-item-order .hui-span {
  background: #f0f2f5 !important;
  color: rgba(0, 0, 0, 0.65) !important;
}

.module3-item {
  background-color: #f7f7f7;
}

.module-6 {
  .border-item-body {
    overflow-y: auto;
    overflow-x: hidden;
    padding: 12px 0px;
  }

  .module-item {
    display: flex;
    align-items: center;
    padding: 6px 20px;
    cursor: pointer;
  }

  // .value,
  // .title {
  //     margin: 0 10px;
  // }

  .value {
    margin: 0 0 0 10px;
    font-size: 14px;
    white-space: nowrap;
    text-overflow: ellipsis;
    overflow: hidden;
    flex: 1;
    font-size: 14px;
    color: rgba(0, 0, 0, 0.85);
    font-weight: 400;
  }

  .time {
    width: 66px;
    text-align: right;
    font-size: 14px;
    color: rgba(0, 0, 0, 0.45);
    white-space: nowrap;
  }
}

.module-7 {
  .border-item-body {
    padding: 21px 0px;
    display: flex;
    align-items: center;
    justify-content: center;

    .carouselcont {
      height: 100%;
      width: calc(100% - 84px);
      margin-left: 8px;
      margin-right: 8px;
    }

    .qhbut {
      width: 21px;
      height: 21px;
      background: var(--el-color-primary);
      border-radius: 50%;
      border: 0px;
      color: #ffffff;
      text-align: center;
    }
  }

  .module-item {
    height: 100%;
    // background-color: #f6f6f6;
    // width: 100%;
    // height: 100%;
    // display: flex;
    // justify-content: center;
  }

  // ::v-deep {
  //     // .el-carousel__arrow {
  //     //     width: 21px;
  //     //     height: 21px;
  //     // }
  //     .el-carousel__arrow--left {
  //         display: none;
  //     }
  //     .el-carousel__arrow--right {
  //         display: none;
  //     }
  // }
}

.module-9 {

  // ::v-deep .el-table {
  //     thead .el-table__cell.is-leaf {
  //         background-color: #fff !important;
  //     }
  // }
  ::v-deep {

    // List header
    .el-table thead {
      height: 53px;

      .el-table__cell.is-leaf {
        background: rgba(19, 90, 251, 0.04) !important;
        // border-radius: 4px 4px 0px 0px;
      }
    }
  }
}

.module-9 {
  // .border-item-body {
  //   padding: 15px 34px 15px 34px;
  // }

  .table-column-code {
    font-size: 14px;
    color: #135afb;
  }
}
</style>
<style lang="scss" scoped>
@media screen and (max-width: 1280px) {}

@media screen and (max-width: 992px) {
  .stagingIndex {
    min-width: 100%;
    padding: 12px;

    .userInfo {
      height: 100px;
      padding: 15px 15px;

      .info-main {
        align-items: center;

        .avatar {
          width: 48px;
          height: 48px;
          margin-right: 12px;
        }

        .info-con {
          .info-con-name {
            font-size: 14px;
            line-height: 20px;
          }

          .info-con-desc {
            font-size: 10px;
            line-height: 20px;
          }
        }
      }

      .info-btns {
        display: none;
      }
    }

    .module-3 {
      flex-direction: column;
      height: auto;
    }

    .module-3 .module-item {
      width: 100%;
      margin-bottom: 15px;
    }
  }

  .module-4 {
    min-height: 480px !important;
  }

  .module-10 {
    height: auto !important;

    .cards {
      flex-wrap: wrap !important;
      gap: 12px;
    }

    .card {
      max-width: calc(50% - 8px); // 2 per row
    }
  }
}

@media screen and (max-width: 768px) {
  .stagingIndex {
    min-width: 100%;
    padding: 12px;

    .userInfo {
      height: 100px;
      padding: 15px 15px;

      .info-main {
        align-items: center;

        .avatar {
          width: 48px;
          height: 48px;
          margin-right: 12px;
        }

        .info-con {
          .info-con-name {
            font-size: 14px;
            line-height: 20px;
          }

          .info-con-desc {
            font-size: 10px;
            line-height: 20px;
          }
        }
      }

      .info-btns {
        display: none;
      }
    }

    .module-3 {
      flex-direction: column;
      height: auto;
    }

    .module-3 .module-item {
      width: 100%;
      margin-bottom: 15px;
    }
  }

  .module-4 {
    min-height: 1150px !important;
  }

  .module-10 {
    height: auto !important;

    .cards {
      flex-wrap: wrap !important;
    }
  }

}

@media screen and (max-width: 576px) {
  .stagingIndex {
    min-width: 100%;
    padding: 12px;

    .userInfo {
      height: 100px;
      padding: 15px 15px;

      .info-main {
        align-items: center;

        .avatar {
          width: 48px;
          height: 48px;
          margin-right: 12px;
        }

        .info-con {
          .info-con-name {
            font-size: 14px;
            line-height: 20px;
          }

          .info-con-desc {
            font-size: 10px;
            line-height: 20px;
          }
        }
      }

      .info-btns {
        display: none;
      }
    }

    .module-3 {
      flex-direction: column;
      height: auto;
    }

    .module-3 .module-item {
      width: 100%;
      margin-bottom: 15px;
    }
  }

  .module-4 {
    min-height: 1140px !important;
  }

  .module-10 {
    height: auto !important;

    .cards {
      flex-direction: column; // Change to one column
      flex-wrap: wrap !important;
      gap: 12px;
    }

    .card {
      max-width: 100%;
      width: 100%;
    }

    .stats {
      flex-direction: column;
      gap: 10px;

      .stat-box {
        width: 100%;
        padding: 12px;
      }
    }
  }
}
</style>
