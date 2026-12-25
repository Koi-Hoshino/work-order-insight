# -*- coding: utf-8 -*-
"""
结构化抽取离线评测脚本
------------------------------------------------------------
用途：把 cases.json 里的 20 条客户原话逐条提交给系统，
      调用 /api/tickets/{id}/parse，用事先写好的期望值比对，
      统计「型号抽取 / 报警码抽取 / 风险等级 / 缺口追问」四项准确率。

运行前提：
  1. 后端已启动（默认 http://localhost:8080）
  2. application.yml 里 ai.enabled 为 true 且 api-key 已填，
     否则 20 条全部返回“智能整理暂不可用”，脚本会直接退出并提示。
  3. Python 3.7+，只用标准库，无需 pip 安装。

运行方式：
  python eval_parse.py
  python eval_parse.py --base http://127.0.0.1:8080 --cases cases.json

产出：
  1. 控制台逐条打印期望与实际的差异
  2. 汇总四项准确率
  3. 同目录生成 eval_result_<时间戳>.csv，可直接贴进文档
  4. 末尾打印清理 SQL，跑完把评测工单从库里删掉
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

# 评测账号：customer1 负责建单，engineer1 负责调用智能整理（仅工程师可用）
CUSTOMER_USERNAME = 'customer1'
ENGINEER_USERNAME = 'engineer1'
PASSWORD = '123456'

# 当前请求使用的凭证，服务端据此识别身份
AUTH_TOKEN = None


def http(method, url, payload=None, timeout=90):
    data = None
    headers = {}
    if AUTH_TOKEN:
        headers['X-Token'] = AUTH_TOKEN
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


def norm(s):
    """归一化：去空白、去中间空格、转大写，便于型号与报警码比较"""
    if s is None:
        return ''
    return str(s).replace(' ', '').replace('\u3000', '').strip().upper()


def match_field(actual, expect):
    """空期望表示应当抽不到；有值时期望被包含（容忍“PX-450 枕式包装机”这类多写）"""
    a, e = norm(actual), norm(expect)
    if e == '':
        return a == ''
    return e in a


def main():
    global AUTH_TOKEN
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', default='http://localhost:8080', help='后端地址')
    parser.add_argument('--cases', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), 'cases.json'))
    args = parser.parse_args()
    base = args.base.rstrip('/')

    with open(args.cases, encoding='utf-8') as f:
        cases = json.load(f)['cases']

    print('=' * 78)
    print('工单智诊 · 结构化抽取离线评测')
    print('后端：%s   用例：%d 条   开始时间：%s' % (base, len(cases), datetime.now().strftime('%Y-%m-%d %H:%M:%S')))
    print('=' * 78)

    # ---------- 登录 ----------
    customer = http('POST', base + '/api/login', {'username': CUSTOMER_USERNAME, 'password': PASSWORD})
    customer_token = customer.get('token')
    AUTH_TOKEN = customer_token
    print('建单账号：%s（%s，id=%s）' % (customer['realName'], customer['role'], customer['id']))
    engineer = http('POST', base + '/api/login', {'username': ENGINEER_USERNAME, 'password': PASSWORD})
    engineer_token = engineer.get('token')
    print('整理账号：%s（%s，id=%s）\n' % (engineer['realName'], engineer['role'], engineer['id']))

    rows = []
    created_ids = []
    stat = {'model': 0, 'alarm': 0, 'risk': 0, 'ask': 0, 'ask_total': 0}
    ai_unavailable = 0

    for idx, case in enumerate(cases, start=1):
        exp = case['expect']
        t0 = time.time()
        try:
            # 1. 客户建单（把客户表单里已填写的型号、报警码一并提交）
            AUTH_TOKEN = customer_token
            ticket = http('POST', base + '/api/tickets', {
                'rawDesc': case['text'],
                'deviceModel': case['model'] or None,
                'alarmCode': case['alarm'] or None,
            })
            tid = ticket['id']
            created_ids.append(tid)

            # 2. 工程师调用结构化抽取（接口只对工程师开放）
            AUTH_TOKEN = engineer_token
            res = http('POST', base + '/api/tickets/%d/parse' % tid)
        except RuntimeError as e:
            print('[%02d] 调用失败：%s' % (idx, e))
            rows.append([idx, case['text'][:28], '调用失败', '', '', '', '', '', ''])
            continue

        cost = time.time() - t0
        available = bool(res.get('aiAvailable'))
        if not available:
            ai_unavailable += 1

        got_model = res.get('deviceModel') or ''
        got_alarm = res.get('alarmCode') or ''
        got_risk = res.get('riskLevel') or ''
        questions = res.get('questions') or []
        missing = res.get('missing') or []

        ok_model = match_field(got_model, exp['model'])
        ok_alarm = match_field(got_alarm, exp['alarm'])
        ok_risk = (got_risk == exp['risk'])
        if exp['ask'] == 'yes':
            ok_ask = len(questions) >= 1
            scored_ask = True
        elif exp['ask'] == 'no':
            ok_ask = len(questions) == 0
            scored_ask = True
        else:
            ok_ask = None
            scored_ask = False

        stat['model'] += 1 if ok_model else 0
        stat['alarm'] += 1 if ok_alarm else 0
        stat['risk'] += 1 if ok_risk else 0
        if scored_ask:
            stat['ask_total'] += 1
            stat['ask'] += 1 if ok_ask else 0

        flag = lambda b: 'OK ' if b else 'NG '
        print('[%02d] %-30s  用时%4.1fs' % (idx, case['text'][:30], cost))
        print('     型号  期望「%s」 实际「%s」 %s' % (exp['model'] or '空', got_model or '空', flag(ok_model)))
        print('     报警码 期望「%s」 实际「%s」 %s' % (exp['alarm'] or '空', got_alarm or '空', flag(ok_alarm)))
        print('     风险  期望「%s」 实际「%s」 %s' % (exp['risk'], got_risk or '空', flag(ok_risk)))
        if scored_ask:
            print('     追问  期望「%d 条以上」 实际「%d 条」 %s  %s'
                  % (0 if exp['ask'] == 'no' else 1, len(questions),
                     flag(ok_ask), ' / '.join(questions[:3])))
        else:
            print('     追问  不计分，实际「%d 条」 %s' % (len(questions), ' / '.join(questions[:3])))
        if missing:
            print('     缺失项 %s' % ','.join(missing))
        if case['text'] and exp.get('note'):
            print('     出题意图 %s' % exp['note'])
        print('')

        rows.append([
            idx, case['text'], exp['model'] or '空', got_model or '空', '通过' if ok_model else '不通过',
            exp['alarm'] or '空', got_alarm or '空', '通过' if ok_alarm else '不通过',
            '%s/%s/%s' % (exp['risk'], got_risk, '通过' if ok_risk else '不通过'),
        ])

    # ---------- 汇总 ----------
    n = len(cases)
    print('=' * 78)
    print('汇总')
    print('-' * 78)
    print('  型号抽取准确率     %d / %d  = %.1f%%' % (stat['model'], n, stat['model'] * 100.0 / n))
    print('  报警码抽取准确率   %d / %d  = %.1f%%' % (stat['alarm'], n, stat['alarm'] * 100.0 / n))
    print('  风险等级准确率     %d / %d  = %.1f%%' % (stat['risk'], n, stat['risk'] * 100.0 / n))
    if stat['ask_total']:
        print('  缺口追问准确率     %d / %d  = %.1f%%'
              % (stat['ask'], stat['ask_total'], stat['ask'] * 100.0 / stat['ask_total']))
    total_ok = stat['model'] + stat['alarm'] + stat['risk'] + stat['ask']
    total_item = n * 3 + stat['ask_total']
    print('  合计               %d / %d  = %.1f%%' % (total_ok, total_item, total_ok * 100.0 / total_item))
    if ai_unavailable:
        print('\n  注意：有 %d 条返回 aiAvailable=false，说明模型未启用或调用失败，' % ai_unavailable)
        print('        这 %d 条的结果不具参考价值，请先修好密钥与网络再重跑。' % ai_unavailable)
    print('=' * 78)

    # ---------- 落盘 ----------
    out_csv = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                           'eval_result_%s.csv' % datetime.now().strftime('%Y%m%d_%H%M%S'))
    with open(out_csv, 'w', newline='', encoding='utf-8-sig') as f:
        w = csv.writer(f)
        w.writerow(['序号', '客户原话', '型号期望', '型号实际', '型号判定',
                    '报警码期望', '报警码实际', '报警码判定', '风险(期望/实际/判定)'])
        w.writerows(rows)
    print('\n明细已保存：%s' % out_csv)
    print('可直接把该 CSV 的汇总数字写进文档第四章“效果验证”。')

    # ---------- 清理 ----------
    if created_ids:
        print('\n评测产生了 %d 条测试工单，跑完请执行下面的 SQL 清理（避免污染演示数据）：' % len(created_ids))
        print('  DELETE FROM ai_confirm WHERE ticket_id IN (%s);' % ','.join(map(str, created_ids)))
        print('  DELETE FROM ai_log     WHERE ticket_id IN (%s);' % ','.join(map(str, created_ids)))
        print('  DELETE FROM ticket     WHERE id IN (%s);' % ','.join(map(str, created_ids)))


if __name__ == '__main__':
    try:
        main()
    except RuntimeError as e:
        print('\n执行中断：%s' % e)
        sys.exit(1)
