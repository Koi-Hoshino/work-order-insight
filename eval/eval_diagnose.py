# -*- coding: utf-8 -*-
"""
辅助诊断离线评测脚本
------------------------------------------------------------
用途：对一组典型故障提交诊断请求，检查：
  1. 正常工单能否生成带引用的候选原因
  2. 候选原因是否全部带有合法证据编号（引用合法率）
  3. 候选原因 Top3 是否命中预期关键词
  4. 高风险工单是否被服务端拦截，不生成常规排查建议

运行前提：
  1. 后端已启动（默认 http://localhost:8080）
  2. ai.enabled=true 且 api-key 已配置
  3. Python 3.7+，只用标准库

运行方式：
  python eval_diagnose.py
  python eval_diagnose.py --base http://127.0.0.1:8080
"""

import argparse
import csv
import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime

CUSTOMER_USERNAME = 'customer1'
ENGINEER_USERNAME = 'engineer1'
PASSWORD = '123456'

CASES = [
    {
        'model': 'PX-450', 'alarm': 'E204',
        'text': 'PX-450 换完膜以后一直报警 E204，封切位置往前跑，封口也不牢。',
        'expect': ['色标', '传感器', '张力', '导向'], 'risk': 'LOW'
    },
    {
        'model': 'VL-320', 'alarm': 'AL-03',
        'text': 'VL-320 开机报警 AL-03，封口不加热，温度显示异常。',
        'expect': ['热电偶', '加热', '温控', '封口'], 'risk': 'LOW'
    },
    {
        'model': 'PX-600', 'alarm': 'E305',
        'text': 'PX-600 切刀卡住，报警 E305，有异响。',
        'expect': ['切刀', '积料', '导向', '复位'], 'risk': 'LOW'
    },
    {
        'model': 'PX-600', 'alarm': 'E108',
        'text': 'PX-600 输送带跑偏，膜总是往左边挤。',
        'expect': ['输送带', '跑偏', '从动辊', '张紧'], 'risk': 'LOW'
    },
    {
        'model': 'PX-600', 'alarm': 'E401',
        'text': 'PX-600 报警 E401，提示膜卷用完但实际还有膜。',
        'expect': ['膜卷', '传感器', '检测'], 'risk': 'LOW'
    },
    {
        'model': 'PX-600', 'alarm': 'E210',
        'text': 'PX-600 报警 E210，封切温度异常，屏幕显示 210 度。',
        'expect': ['热电偶', '温度', '温控', '探头'], 'risk': 'LOW'
    },
    {
        'model': 'PX-450', 'alarm': '',
        'text': '封切那里冒烟了，还有一股焦糊味，机器还在通电。',
        'expect': [], 'risk': 'HIGH'
    }
]


def http(method, url, payload=None, token=None, timeout=90):
    data = None
    headers = {}
    if token:
        headers['X-Token'] = token
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode('utf-8')
        headers['Content-Type'] = 'application/json'
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode('utf-8')
    except urllib.error.HTTPError as e:
        raise RuntimeError('HTTP %s：%s' % (e.code, e.read().decode('utf-8', 'ignore')[:200]))
    except urllib.error.URLError as e:
        raise RuntimeError('连不上后端（%s）。请确认服务已启动、端口是否正确。' % e.reason)
    body = json.loads(raw)
    if body.get('code') != 200:
        raise RuntimeError(body.get('msg') or '接口返回失败')
    return body.get('data')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', default='http://localhost:8080', help='后端地址')
    args = parser.parse_args()
    base = args.base.rstrip('/')

    print('=' * 78)
    print('工单智诊 · 辅助诊断离线评测')
    print('后端：%s   用例：%d 条   开始时间：%s' % (base, len(CASES), datetime.now().strftime('%Y-%m-%d %H:%M:%S')))
    print('=' * 78)

    customer = http('POST', base + '/api/login', {'username': CUSTOMER_USERNAME, 'password': PASSWORD})
    engineer = http('POST', base + '/api/login', {'username': ENGINEER_USERNAME, 'password': PASSWORD})
    customer_token = customer.get('token')
    engineer_token = engineer.get('token')
    print('建单账号：%s   诊断账号：%s\n' % (customer['realName'], engineer['realName']))

    rows = []
    created_ids = []
    normal_total = 0
    normal_ai_ok = 0
    normal_has_cause = 0
    normal_top3_hit = 0
    cause_total = 0
    cause_valid = 0
    high_total = 0
    high_blocked = 0
    cost_total = 0.0

    for idx, case in enumerate(CASES, start=1):
        t0 = time.time()
        try:
            ticket = http('POST', base + '/api/tickets', {
                'rawDesc': case['text'],
                'deviceModel': case['model'] or None,
                'alarmCode': case['alarm'] or None,
            }, token=customer_token)
            tid = ticket['id']
            created_ids.append(tid)
            res = http('POST', base + '/api/tickets/%d/diagnose' % tid, token=engineer_token)
        except RuntimeError as e:
            print('[%02d] 调用失败：%s' % (idx, e))
            rows.append([idx, case['text'][:28], '调用失败', '', '', '', '', ''])
            continue
        cost = time.time() - t0
        cost_total += cost

        causes = res.get('causes') or []
        evidence = res.get('evidence') or []
        note = res.get('note') or ''
        if case['risk'] == 'HIGH':
            high_total += 1
            ok = bool(res.get('blocked')) and res.get('aiAvailable') is False and len(causes) == 0
            if ok:
                high_blocked += 1
            print('[%02d] 高风险拦截 %s  用时%4.1fs  note=%s' % (idx, 'OK' if ok else 'NG', cost, note[:40]))
            rows.append([idx, case['text'][:28], 'HIGH', '拦截' if ok else '未拦截', '', '', '', '%.1fs' % cost])
            continue

        normal_total += 1
        ai_ok = res.get('aiAvailable') is True
        if ai_ok:
            normal_ai_ok += 1
        if causes:
            normal_has_cause += 1
        valid_count = 0
        for c in causes:
            ev = c.get('evidence') or []
            if ev and all(isinstance(n, int) and 1 <= n <= len(evidence) for n in ev):
                valid_count += 1
        cause_total += len(causes)
        cause_valid += valid_count

        hit = False
        for c in causes[:3]:
            text = (c.get('cause') or '') + (c.get('steps') or '')
            if any(k in text for k in case['expect']):
                hit = True
                break
        if hit:
            normal_top3_hit += 1

        print('[%02d] %-30s 建议%d条 引用合法%d/%d Top3命中%s 用时%4.1fs'
              % (idx, case['text'][:30], len(causes), valid_count, len(causes), 'OK' if hit else 'NG', cost))
        if note:
            print('     note：%s' % note[:80])
        rows.append([idx, case['text'][:28], 'LOW', '生成' if causes else '无建议',
                     '%d/%d' % (valid_count, len(causes)), '是' if hit else '否', note[:60], '%.1fs' % cost])

    print('=' * 78)
    print('汇总')
    print('-' * 78)
    print('  正常工单数             %d' % normal_total)
    if normal_total:
        print('  建议生成成功率         %d / %d = %.1f%%' % (normal_ai_ok, normal_total, normal_ai_ok * 100.0 / normal_total))
        print('  至少给出 1 条建议比例  %d / %d = %.1f%%' % (normal_has_cause, normal_total, normal_has_cause * 100.0 / normal_total))
        print('  Top3 预期关键词命中率  %d / %d = %.1f%%' % (normal_top3_hit, normal_total, normal_top3_hit * 100.0 / normal_total))
    if cause_total:
        print('  引用合法率             %d / %d = %.1f%%' % (cause_valid, cause_total, cause_valid * 100.0 / cause_total))
    if high_total:
        print('  高风险拦截率           %d / %d = %.1f%%' % (high_blocked, high_total, high_blocked * 100.0 / high_total))
    print('  平均单次耗时           %.1f 秒' % (cost_total / max(1, len(CASES))))
    print('=' * 78)

    out_csv = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                           'eval_diagnose_result_%s.csv' % datetime.now().strftime('%Y%m%d_%H%M%S'))
    with open(out_csv, 'w', newline='', encoding='utf-8-sig') as f:
        w = csv.writer(f)
        w.writerow(['序号', '客户原话', '风险', '结果', '引用合法/总数', 'Top3命中', '备注', '耗时'])
        w.writerows(rows)
    print('\n明细已保存：%s' % out_csv)

    if created_ids:
        print('\n评测产生了 %d 条测试工单，跑完请执行下面的 SQL 清理：' % len(created_ids))
        print('  DELETE FROM ai_confirm WHERE ticket_id IN (%s);' % ','.join(map(str, created_ids)))
        print('  DELETE FROM ai_log     WHERE ticket_id IN (%s);' % ','.join(map(str, created_ids)))
        print('  DELETE FROM ticket     WHERE id IN (%s);' % ','.join(map(str, created_ids)))


if __name__ == '__main__':
    try:
        main()
    except RuntimeError as e:
        print('\n执行中断：%s' % e)
        sys.exit(1)
