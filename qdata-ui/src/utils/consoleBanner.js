/*
 * Copyright © 2025-present Jiangsu Qiantong Technology Co., Ltd.
 *
 * This file is part of qData Data Middle Platform (Open Source Edition).
 *
 * qData is licensed under Apache License 2.0 with additional qData terms.
 * You may use qData for commercial purposes, but you may not remove, hide,
 * modify, or replace the qData logo, copyright notices, license notices,
 * or attribution information without a separate commercial license.
 *
 * White-label use, OEM distribution, rebranding, or presenting qData as
 * another product requires separate commercial authorization from
 * Jiangsu Qiantong Technology Co., Ltd.
 *
 * Business License: https://community.qdata.tech/business/policy.html
 * See the LICENSE file in the project root for full license information.
 */

import packageInfo from '../../package.json'

const logo = [
  '           ____            _            ',
  '    __ _  |  _ \\    __ _  | |_    __ _  ',
  '   / _` | | | | |  / _` | | __|  / _` | ',
  '  | (_| | | |_| | | (_| | | |_  | (_| | ',
  '   \\__, | |____/   \\__,_|  \\__|  \\__,_| ',
  '      |_|                                '
].join('\n')

const createStyles = () => {
  const rootStyles = getComputedStyle(document.documentElement)
  const primaryColor = rootStyles.getPropertyValue('--el-color-primary').trim() || '#2666fb'
  const primaryLightColor = rootStyles.getPropertyValue('--el-color-primary-light-9').trim() || '#e9effe'

  return {
    logo: [
      `color: ${primaryColor}`,
      'font-family: Menlo, Monaco, Consolas, monospace',
      'font-size: 13px',
      'font-weight: 700',
      'line-height: 1.2',
      `text-shadow: 0 1px 0 ${primaryLightColor}`
    ].join(';'),
    brand: [
      `background: ${primaryColor}`,
      'border-radius: 5px 0 0 5px',
      'color: #FFFFFF',
      'font-size: 12px',
      'font-weight: 700',
      'padding: 4px 10px'
    ].join(';'),
    version: [
      `background: ${primaryLightColor}`,
      'border-radius: 0 5px 5px 0',
      `color: ${primaryColor}`,
      'font-size: 12px',
      'font-weight: 700',
      'padding: 4px 10px'
    ].join(';')
  }
}

export function printConsoleBanner() {
  const styles = createStyles()
  const segments = [
    { text: `${logo}\n\n`, style: styles.logo },
    { text: 'VERSION', style: styles.brand },
    { text: `${packageInfo.version} `, style: styles.version }
  ]

  console.info(
    segments.map(({ text }) => `%c${text}`).join(''),
    ...segments.map(({ style }) => style)
  )
}
