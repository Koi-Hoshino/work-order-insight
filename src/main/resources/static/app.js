/* 工单智诊 前端逻辑：Vue 3 + Element Plus（均为本地引入，无需构建） */

const { createApp } = Vue;
const { ElMessage, ElMessageBox } = ElementPlus;

/* ---------- 简易请求封装，统一处理业务码 ---------- */
async function api(method, url, body) {
  const opt = { method: method, headers: {} };
  const token = localStorage.getItem('workorder_token');
  if (token) {
    opt.headers['X-Token'] = token;
  }
  if (body !== undefined && body !== null) {
    opt.headers['Content-Type'] = 'application/json';
    opt.body = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch(url, opt);
  } catch (e) {
    throw new Error('网络异常，请确认后端服务已启动');
  }
  let json;
  try {
    json = await res.json();
  } catch (e) {
    throw new Error('服务器返回内容无法解析');
  }
  if (json.code === 401) {
    localStorage.removeItem('workorder_user');
    localStorage.removeItem('workorder_token');
    window.dispatchEvent(new CustomEvent('auth-expired'));
    throw new Error(json.msg || '登录已失效，请重新登录');
  }
  if (json.code !== 200) {
    throw new Error(json.msg || '请求失败');
  }
  return json.data;
}

createApp({
  data() {
    return {
      user: null,
      logging: false,
      loginForm: { username: '', password: '' },

      view: 'list',
      navItems: [],

      /* 列表 */
      listLoading: false,
      listError: '',
      tickets: [],
      page: 1,
      pageSize: 10,
      total: 0,
      filters: { keyword: '', status: '', mine: false },
      stats: { total: 0, pending: 0, processing: 0, closed: 0, avgHours: 0 },

      /* 派单员 */
      engineers: [],
      dispatching: false,
      dispatchForm: { engineerId: null },

      /* 知识库管理员：案例审核 */
      kbAdminLoading: false,
      kbAdminError: '',
      kbAdmin: { list: [], pending: 0, published: 0, rejected: 0, archived: 0 },
      kbAdminFilter: { status: '', model: '' },

      /* 统计看板 */
      dashboardLoading: false,
      dashboardError: '',
      dashboard: {
        total: 0, pending: 0, processing: 0, closed: 0, avgHours: 0,
        confirmTotal: 0, matchCount: 0, suggestRate: 0, highRisk: 0,
        caseCount: 0, pendingCaseCount: 0, chunkCount: 0, modelDist: [], alarmTop: [], daily: []
      },

      /* 看板：AI 建议 × 工程师结论 对照矩阵 */
      verdict: { rows: [], match: 0, mismatch: 0, unknown: 0, total: 0, rate: 0 },
      /** 工单态势的展示形态：ring＝双层圆环（默认），rose＝玫瑰图 */
      modelChartType: 'ring',
      /* 看板：AI 建议闭环与知识盲区 */
      loop: { nodes: [], links: [], matchCount: 0 },
      blind: { models: [], alarms: [], cells: [], totalBad: 0, totalJudge: 0 },
      /* 看板：阶段耗时（等待受理 / 诊断处理 / 全流程） */
      stage: { stages: [], sample: 0 },

      /* 右下角小助手 */
      assistant: {
        open: false,
        input: '',
        sending: false,
        messages: [],
        quick: ['封口不牢怎么排查', '色标报警怎么处理', '膜跑偏怎么办']
      },
      /** 小助手拖动后的位置，null 表示停在默认的右下角 */
      asstPos: { left: null, top: null },

      /* 工单提醒（工程师） */
      reminders: [],
      reminderUnread: 0,
      reminding: false,

      /* 新建 */
      creating: false,
      createForm: { rawDesc: '', deviceModel: '', alarmCode: '' },
      recentTickets: [],
      createRules: {
        rawDesc: [
          { required: true, message: '请填写故障描述', trigger: 'blur' },
          { min: 8, message: '描述太短了，至少写 8 个字，方便工程师判断', trigger: 'blur' }
        ]
      },

      /* 详情 */
      detailLoading: false,
      ticket: null,
      confirms: [],
      aiLogs: [],
      images: [],
      uploading: false,
      parsing: false,
      parseResult: null,
      diagnosing: false,
      diagResult: null,
      verdicts: {},
      similarCases: [],
      claiming: false,
      finishing: false,
      finishForm: { rootCause: '', solution: '' },

      /* 知识库 */
      kbTab: 'chunk',      kbLoading: false,
      kbError: '',
      kbForm: { model: '', keyword: '' },
      kbList: [],
      kbCases: [],
      expandedChunkId: null,
      drawer: { visible: false, chunk: null }
    };
  },

  computed: {
    isCustomer() {
      return this.user && this.user.role === 'CUSTOMER';
    },
    isEngineer() {
      return this.user && this.user.role === 'ENGINEER';
    },
    isDispatcher() {
      return this.user && this.user.role === 'DISPATCHER';
    },
    isManager() {
      return this.user && this.user.role === 'MANAGER';
    },
    isKbAdmin() {
      return this.user && this.user.role === 'KB_ADMIN';
    },
    /** 工程师与报修客户可以上传现场照片 */
    canUploadImage() {
      return this.isEngineer || this.isCustomer;
    },
    /** 知识库小助手：客户、工程师、知识库管理员、企业管理者都能用，派单员不接触设备资料 */
    canUseAssistant() {
      return this.isCustomer || this.isEngineer || this.isKbAdmin || this.isManager;
    },
    /** 阶段耗时结论：直接点出中位耗时最长的一段，看板上不留给读者自己比 */
    stageNote() {
      const stages = (this.stage && this.stage.stages) || [];
      const wait = stages.find((s) => s.key === 'wait');
      const handle = stages.find((s) => s.key === 'handle');
      if (!wait || !handle) return '';
      const total = (wait.median || 0) + (handle.median || 0);
      if (!total) return '两段中位耗时都不足 1 分钟，样本集中在极短时间内完成。';
      const slow = (wait.median || 0) >= (handle.median || 0) ? wait : handle;
      return '中位耗时最长的是「' + slow.name + '」，' + this.fmtMinutes(slow.median)
        + '，占全流程约 ' + Math.round((slow.median || 0) * 100 / total) + '%。';
    },
    /** 拖动过就按绝对定位摆放，否则保持默认右下角 */
    asstStyle() {
      if (this.asstPos.left === null) {
        return {};
      }
      return {
        left: this.asstPos.left + 'px',
        top: this.asstPos.top + 'px',
        right: 'auto',
        bottom: 'auto'
      };
    },
    imageUrls() {
      return this.images.map((i) => '/uploads/' + i.fileName);
    },
    /** 工单进度条：待接单 1，处理中 2，已关闭 4 */
    flowStep() {
      if (!this.ticket) return 0;
      if (this.ticket.status === 'CLOSED') return 4;
      if (this.ticket.status === 'PROCESSING') return 2;
      return 1;
    },
    /** 只有接单工程师、且工单在处理中时才能判断建议和关单 */
    canHandle() {
      return this.isEngineer && this.ticket
          && this.ticket.status === 'PROCESSING'
          && this.ticket.engineerId === this.user.id;
    },
    currentTitle() {
      if (this.view === 'list' && this.isManager) return '工单监督';
      const map = {
        home: '系统概览', list: '工单列表', create: '新建报修', detail: '工单详情',
        kb: '知识库', kbAdmin: '案例审核', dashboard: '统计看板'
      };
      return map[this.view] || '';
    },
    maxModelCount() {
      return Math.max.apply(null, [1].concat((this.dashboard.modelDist || []).map(m => m.cnt)));
    },
    maxAlarmCount() {
      return Math.max.apply(null, [1].concat((this.dashboard.alarmTop || []).map(a => a.cnt)));
    },
    maxDailyCount() {
      return Math.max.apply(null, [1].concat((this.dashboard.daily || []).map(d => d.cnt)));
    },
    /** 顶栏右侧日期：交代当前上下文，不做装饰性假数据 */
    todayText() {
      const d = new Date();
      const week = ['日', '一', '二', '三', '四', '五', '六'][d.getDay()];
      return d.getFullYear() + ' 年 ' + (d.getMonth() + 1) + ' 月 ' + d.getDate() + ' 日 星期' + week;
    },
    /** 诊断链路：每一步都取本单真实数据，没有数据就显示"—"而不是编数字 */
    linkSteps() {
      const t = this.ticket || {};
      const d = this.diagResult || {};
      const causes = d.causes || [];
      let evidence = 0;
      causes.forEach((c) => {
        const ids = c.evidenceIds || c.evidence || [];
        evidence += Array.isArray(ids) ? ids.length : 1;
      });
      const parsedFields = [t.deviceModel, t.alarmCode].filter(Boolean).length;
      return [
        { label: '读取原话', value: t.rawDesc ? '1 条' : '—', note: '客户提交' },
        { label: '整理要点', value: parsedFields ? parsedFields + ' 项' : '待补', note: '型号 / 报警码' },
        { label: '命中手册', value: evidence ? evidence + ' 条' : '—', note: '带编号引用' },
        { label: '相似案例', value: (this.similarCases || []).length + ' 条', note: '已发布' },
        { label: '候选原因', value: causes.length ? causes.length + ' 条' : '—', note: '待人工判断' },
        { label: '人工判断', value: (this.confirms || []).length ? (this.confirms || []).length + ' 条' : '未判断', note: '符合 / 不符合' },
        { label: '关单沉淀', value: t.status === 'CLOSED' ? '已关单' : '进行中', note: '生成案例' }
      ];
    },
    /** 外部检索关键词：型号 + 报警码，缺省时退回故障描述前几个字 */
    extKeyword() {      const t = this.ticket || {};
      const parts = [t.deviceModel, t.alarmCode].filter(Boolean);
      if (!parts.length && t.rawDesc) parts.push(String(t.rawDesc).slice(0, 12));
      parts.push('包装机');
      return parts.join(' ');
    }
  },
  mounted() {
    // 图表实例挂在非响应式对象上，避免 Vue 深度代理 canvas 对象
    this._charts = {};
    window.addEventListener('resize', this.resizeCharts);
    window.addEventListener('auth-expired', () => {
      this.user = null;
      this.ticket = null;
      this.parseResult = null;
      this.diagResult = null;
      this.view = 'list';
    });
    const saved = localStorage.getItem('workorder_user');
    if (saved) {
      try {
        this.user = JSON.parse(saved);
        this.afterLogin();
      } catch (e) {
        localStorage.removeItem('workorder_user');
      }
    }
    // 工程师端 30 秒轮询一次提醒，管理者催办后不用手动刷新
    this._reminderTimer = setInterval(() => {
      if (this.user && this.isEngineer) {
        this.loadReminders();
      }
    }, 30000);
  },

  methods: {
    /* ---------- 时间显示 ---------- */
    fmtTime(v) {
      if (!v) return '';
      const s = String(v).replace('T', ' ');
      return s.replace(/\.\d+.*$/, '').slice(0, 16);
    },
    gapText(a, b) {
      if (!a || !b) return '';
      const t1 = new Date(String(a).replace(' ', 'T')).getTime();
      const t2 = new Date(String(b).replace(' ', 'T')).getTime();
      if (isNaN(t1) || isNaN(t2) || t2 <= t1) return '';
      const min = Math.round((t2 - t1) / 60000);
      if (min < 1) return '不到 1 分钟';
      if (min < 60) return min + ' 分钟';
      const h = Math.floor(min / 60);
      const m = min % 60;
      return m ? h + ' 小时 ' + m + ' 分钟' : h + ' 小时';
    },
    /** 分钟数转可读时长，供阶段耗时图的标签与结论共用 */
    fmtMinutes(min) {
      const m = Math.max(0, Math.round(Number(min) || 0));
      if (m < 60) return m + ' 分钟';
      const h = Math.floor(m / 60);
      const r = m % 60;
      return r ? h + ' 小时 ' + r + ' 分钟' : h + ' 小时';
    },

    /* ---------- 登录 ---------- */
    fillAccount(name) {
      this.loginForm.username = name;
      this.loginForm.password = '123456';
    },
    async doLogin() {
      if (!this.loginForm.username || !this.loginForm.password) {
        ElMessage.warning('请输入账号和密码');
        return;
      }
      this.logging = true;
      try {
        this.user = await api('POST', '/api/login', this.loginForm);
        localStorage.setItem('workorder_user', JSON.stringify(this.user));
        localStorage.setItem('workorder_token', this.user.token || '');
        ElMessage.success('登录成功');
        this.afterLogin();
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.logging = false;
      }
    },
    afterLogin() {
      // 换账号进来必须是干净的对话与提醒，避免看到上一个人的内容
      this.resetAssistant();
      this.reminders = [];
      this.reminderUnread = 0;
      if (this.isManager) {
        this.navItems = [{ key: 'home', label: '概览' }, { key: 'dashboard', label: '统计看板' }, { key: 'list', label: '工单监督' }];
        this.view = 'dashboard';
        this.loadDashboard();
        return;
      }
      if (this.isKbAdmin) {
        this.navItems = [{ key: 'home', label: '概览' }, { key: 'kbAdmin', label: '案例审核' }, { key: 'kb', label: '手册资料' }];
        this.view = 'kbAdmin';
        this.loadKbAdmin();
        return;
      }
      if (this.isDispatcher) {
        this.navItems = [{ key: 'home', label: '概览' }, { key: 'list', label: '工单池' }];
        this.view = 'list';
        this.loadList();
        this.loadEngineers();
        return;
      }
      this.navItems = this.isCustomer
          ? [{ key: 'home', label: '概览' }, { key: 'list', label: '我的工单' }, { key: 'create', label: '新建报修' }]
          : [{ key: 'home', label: '概览' }, { key: 'list', label: '工单池' }, { key: 'dashboard', label: '统计看板' }, { key: 'kb', label: '知识库' }];
      this.view = 'list';
      this.loadList();
      if (this.isEngineer) {
        this.loadReminders();
      }
    },
    async logout() {
      try {
        await api('POST', '/api/logout');
      } catch (e) {
        /* 凭证已失效也直接回登录页 */
      }
      this.user = null;
      localStorage.removeItem('workorder_user');
      localStorage.removeItem('workorder_token');
      this.ticket = null;
      this.parseResult = null;
      this.diagResult = null;
      this.engineers = [];
      this.dispatchForm.engineerId = null;
      this.loginForm.password = '';
      // 退出时清掉对话与提醒，避免下一个人登录后看到上一个人的内容
      this.resetAssistant();
      this.reminders = [];
      this.reminderUnread = 0;
      this.asstPos = { left: null, top: null };
    },

    roleText(role) {
      return {
        CUSTOMER: '客户',
        ENGINEER: '售后工程师',
        DISPATCHER: '派单员',
        KB_ADMIN: '知识库管理员',
        MANAGER: '企业管理者'
      }[role] || role;
    },

    switchView(key) {
      this.view = key;
      if (key === 'home') this.loadList();
      if (key === 'list') this.loadList();
      if (key === 'kb') this.loadKb();
      if (key === 'kbAdmin') this.loadKbAdmin();
      if (key === 'dashboard') this.loadDashboard();
      if (key === 'create') {
        this.createForm = { rawDesc: '', deviceModel: '', alarmCode: '' };
        this.loadRecentTickets();
      }
    },
    /** 新建报修页右侧展示客户最近的 3 条报修，便于对照历史问题 */
    async loadRecentTickets() {
      try {
        const data = await api('GET', '/api/tickets?page=1&pageSize=3');
        this.recentTickets = data.list || [];
      } catch (e) {
        this.recentTickets = [];
      }
    },
    search() {
      this.page = 1;
      this.loadList();
    },
    onPageChange(p) {
      this.page = p;
      this.loadList();
    },
    resetFilter() {
      this.filters = { keyword: '', status: '', mine: false };
      this.page = 1;
      this.loadList();
    },

    /** 管理者看板下钻：点击统计卡进入工单监督，并按状态筛选 */
    drillDown(status) {
      if (!this.isManager) return;
      this.filters = { keyword: '', status: status || '', mine: false };
      this.page = 1;
      this.view = 'list';
      this.loadList();
    },

    /** 概览与列表顶部的统计块：点击按状态筛选下方列表，避免做成没有反应的卡片 */
    openStat(status) {
      this.filters = { keyword: '', status: status || '', mine: false };
      this.page = 1;
      this.view = 'list';
      this.loadList();
    },

    /** 案例审核顶部统计块：点击按审核状态筛选下方案例 */
    openKbStat(status) {
      this.kbAdminFilter.status = status || '';
      this.loadKbAdmin();
    },

    /** 工单态势下钻：点玫瑰图扇区，按型号关键字进入工单列表 */
    drillToModel(model) {
      this.filters = { keyword: model, status: '', mine: false };
      this.page = 1;
      this.view = 'list';
      this.loadList();
      ElMessage.success('已按型号 ' + model + ' 筛选工单');
    },

    /** 工单态势下钻：点圆环内圈，按处理状态进入工单列表 */
    drillToStatus(status) {
      this.filters = { keyword: '', status: status, mine: false };
      this.page = 1;
      this.view = 'list';
      this.loadList();
      ElMessage.success('已按状态「' + this.statusText(status) + '」筛选工单');
    },

    /** 闭环节点跳转：手册命中 / 审核回流 去知识库，其余去工单列表 */
    openLoopNode(name) {
      if ((name === '手册命中' || name === '审核回流') && (this.isEngineer || this.isKbAdmin)) {
        this.switchView('kb');
        return;
      }
      this.switchView('list');
    },

    /** 工单态势形态切换：圆环 / 玫瑰，两种都用同一份聚合数据 */
    switchModelChart(type) {
      if (this.modelChartType === type) {
        return;
      }
      this.modelChartType = type;
      this.$nextTick(() => this.renderDashboardCharts());
    },

    /* ---------- 列表 ---------- */
    async loadList() {
      this.listLoading = true;
      this.listError = '';
      try {
        const params = ['page=' + this.page, 'pageSize=' + this.pageSize];
        if (this.filters.status) params.push('status=' + encodeURIComponent(this.filters.status));
        if (this.filters.keyword) params.push('keyword=' + encodeURIComponent(this.filters.keyword));
        if (this.isEngineer && this.filters.mine) params.push('mine=1');
        const res = await api('GET', '/api/tickets?' + params.join('&'));
        this.tickets = res.list || [];
        this.total = res.total || 0;
        if (this.isEngineer || this.isDispatcher || this.isManager) {
          // 工程师、派单员、企业管理者看全平台统计
          this.stats = await api('GET', '/api/stats/overview');
        } else {
          // 客户只看自己的数据，不暴露其他客户的工单量与处理时长
          const mine = await api('GET', '/api/tickets?page=1&pageSize=100');
          this.stats = this.calcStats(mine.list || []);
        }
      } catch (e) {
        this.listError = e.message;
        ElMessage.error(e.message);
      } finally {
        this.listLoading = false;
      }
    },

    calcStats(list) {
      const result = { total: list.length, pending: 0, processing: 0, closed: 0, avgHours: 0 };
      let minutes = 0;
      let closedCount = 0;
      list.forEach(t => {
        if (t.status === 'PENDING') result.pending++;
        if (t.status === 'PROCESSING') result.processing++;
        if (t.status === 'CLOSED') {
          result.closed++;
          if (t.createTime && t.closeTime) {
            const start = new Date(String(t.createTime).replace(' ', 'T')).getTime();
            const end = new Date(String(t.closeTime).replace(' ', 'T')).getTime();
            if (!isNaN(start) && !isNaN(end) && end > start) {
              minutes += (end - start) / 60000;
              closedCount++;
            }
          }
        }
      });
      result.avgHours = closedCount ? Math.round((minutes / closedCount / 60) * 10) / 10 : 0;
      return result;
    },

    statusText(s) {
      return { PENDING: '待接单', PROCESSING: '处理中', CLOSED: '已关闭' }[s] || s;
    },
    statusType(s) {
      return { PENDING: 'warning', PROCESSING: 'primary', CLOSED: 'info' }[s] || 'info';
    },

    /* ---------- 新建报修 ---------- */
    async submitCreate() {
      const ok = await this.$refs.createFormRef.validate().catch(() => false);
      if (!ok) return;
      this.creating = true;
      try {
        const ticket = await api('POST', '/api/tickets', {
          rawDesc: this.createForm.rawDesc,
          deviceModel: this.createForm.deviceModel,
          alarmCode: this.createForm.alarmCode
        });
        ElMessage.success('报修提交成功');
        this.createForm = { rawDesc: '', deviceModel: '', alarmCode: '' };
        this.openDetail(ticket);
        this.loadList();
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.creating = false;
      }
    },

    /* ---------- 详情 ---------- */
    async openDetail(row) {
      const id = row.id || row;
      this.view = 'detail';
      this.detailLoading = true;
      this.parseResult = null;
      this.diagResult = null;
      this.aiLogs = [];
      this.verdicts = {};
      this.similarCases = [];
      this.finishForm = { rootCause: '', solution: '' };
      this.dispatchForm = { engineerId: null };
      if (this.isDispatcher) this.loadEngineers();
      try {
        const data = await api('GET', this.detailUrl(id));
        this.ticket = data.ticket;
        this.confirms = data.confirms || [];
        this.images = data.images || [];
        this.aiLogs = data.aiLogs || [];
        this.similarCases = data.similar || [];
        // 后端持久化的最近一次诊断建议，刷新页面后仍能回显
        this.diagResult = data.diagnosis || null;
        // 已经整理过就先把上次的抽取结果展示出来
        if (this.ticket.aiSummary) {
          try {
            const parsed = JSON.parse(this.ticket.aiSummary);
            parsed.aiAvailable = true;
            this.parseResult = parsed;
          } catch (e) { /* 历史数据格式不对就忽略 */ }
        }
        this.applyConfirmVerdicts();
      } catch (e) {
        ElMessage.error(e.message);
        this.ticket = null;
      } finally {
        this.detailLoading = false;
      }
    },

    /** 详情地址：身份由请求头 X-Token 携带，后端据此决定是否下发相似历史工单 */
    detailUrl(id) {
      return '/api/tickets/' + id;
    },
    /** 重新拉取详情，保证留痕、判断记录与工单主体同步 */
    async refreshDetail() {
      const data = await api('GET', this.detailUrl(this.ticket.id));
      this.ticket = data.ticket;
      this.confirms = data.confirms || [];
      this.aiLogs = data.aiLogs || [];
      this.similarCases = data.similar || [];
      this.diagResult = data.diagnosis || null;
      this.applyConfirmVerdicts();
    },
    /** 把已保存的判断记录回填到当前候选原因按钮上 */
    applyConfirmVerdicts() {
      this.verdicts = {};
      if (!this.diagResult || !this.diagResult.causes) return;
      const confirms = this.confirms || [];
      this.diagResult.causes.forEach((c, i) => {
        const hit = confirms.find(r => r.causeText === c.cause);
        if (hit) this.verdicts[i] = hit.verdict;
      });
    },

    async doParse() {
      this.parsing = true;
      try {
        this.parseResult = await api('POST', '/api/tickets/' + this.ticket.id + '/parse');
        if (this.parseResult.aiAvailable) {
          ElMessage.success('整理完成');
          // 抽取后型号可能被补全，同时刷新留痕
          await this.refreshDetail();
        } else {
          ElMessage.warning(this.parseResult.message || '智能整理暂不可用');
        }
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.parsing = false;
      }
    },

    async doDiagnose() {
      this.diagnosing = true;
      try {
        this.diagResult = await api('POST', '/api/tickets/' + this.ticket.id + '/diagnose');
        if (this.diagResult.aiAvailable) {
          ElMessage.success('已生成排查建议');
          await this.refreshDetail();
        } else {
          ElMessage.warning(this.diagResult.note || '暂无可用的排查建议');
        }
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.diagnosing = false;
      }
    },

      /** 工程师复核高风险：确认属于历史描述或已停机后收起红色警示 */
      async verifyRisk() {
          let note = '';
          try {
              const r = await ElMessageBox.prompt('确认该工单当前无安全风险？可补充一句判断依据。', '核实风险等级', {
                  confirmButtonText: '确认核实',
                  cancelButtonText: '取消',
                  inputPlaceholder: '选填，例如：冒烟为上次维修，本次已停机检查'
              });
              note = r.value || '';
          } catch (e) {
              return;  // 点了取消
          }
          try {
              this.ticket = await api('POST', '/api/tickets/' + this.ticket.id + '/verify-risk',
                  { verified: true, note: note });
              await this.refreshDetail();
              ElMessage.success('已标记核实，警示已收起');
          } catch (e) {
              ElMessage.error(e.message);
          }
      },

      /** 撤销核实，恢复红色警示 */
      async undoVerifyRisk() {
          try {
              this.ticket = await api('POST', '/api/tickets/' + this.ticket.id + '/verify-risk',
                  { verified: false });
              await this.refreshDetail();
              ElMessage.success('已恢复风险警示');
          } catch (e) {
              ElMessage.error(e.message);
          }
      },

    verdictOf(index) {
      return this.verdicts[index] || '';
    },
    async doConfirm(index, cause, verdict) {
      try {
        await api('POST', '/api/tickets/' + this.ticket.id + '/confirm', {
          causeText: cause.cause,
          verdict: verdict
        });
        this.verdicts[index] = verdict;
        await this.refreshDetail();
        ElMessage.success('已记录判断');
      } catch (e) {
        ElMessage.error(e.message);
      }
    },
    verdictText(v) {
      return { MATCH: '符合', MISMATCH: '不符合', UNKNOWN: '无法判断' }[v] || v;
    },
    verdictTag(v) {
      return { MATCH: 'success', MISMATCH: 'danger', UNKNOWN: 'warning' }[v] || 'info';
    },

    async doClaim() {
      this.claiming = true;
      try {
        await api('POST', '/api/tickets/' + this.ticket.id + '/claim');
        ElMessage.success('接单成功');
        await this.openDetail(this.ticket.id);
        this.loadList();
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.claiming = false;
      }
    },

    /* ---------- 派单员 ---------- */
    async loadEngineers() {
      try {
        this.engineers = await api('GET', '/api/users/engineers');
      } catch (e) {
        ElMessage.error(e.message);
      }
    },
    async doDispatch() {
      if (!this.dispatchForm.engineerId) {
        ElMessage.warning('请先选择售后工程师');
        return;
      }
      try {
        await ElMessageBox.confirm('确认将该工单指派给所选工程师？派单后工单进入处理中。', '确认派单', {
          confirmButtonText: '确认派单',
          cancelButtonText: '取消',
          type: 'warning'
        });
      } catch (e) {
        return;
      }
      this.dispatching = true;
      try {
        await api('POST', '/api/tickets/' + this.ticket.id + '/dispatch', {
          engineerId: this.dispatchForm.engineerId
        });
        ElMessage.success('派单成功');
        await this.openDetail(this.ticket.id);
        this.loadList();
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.dispatching = false;
      }
    },

    async doFinish() {
      if (!this.finishForm.rootCause.trim() || !this.finishForm.solution.trim()) {
        ElMessage.warning('根因和处理措施都要填写');
        return;
      }
      try {
        await ElMessageBox.confirm('确认关闭该工单？关单后本次维修会沉淀为案例。', '关闭工单', {
          confirmButtonText: '确认关单',
          cancelButtonText: '再检查一下',
          type: 'warning'
        });
      } catch (e) {
        return;
      }
      this.finishing = true;
      try {
        await api('POST', '/api/tickets/' + this.ticket.id + '/finish', {
          rootCause: this.finishForm.rootCause,
          solution: this.finishForm.solution
        });
        ElMessage.success('已关单，案例已沉淀');
        await this.openDetail(this.ticket.id);
        this.loadList();
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.finishing = false;
      }
    },

    openEvidence(no) {
      const list = (this.diagResult && this.diagResult.evidence) || [];
      const hit = list.find(e => e.no === no);
      if (hit) {
        this.drawer.chunk = hit;
        this.drawer.visible = true;
      }
    },

    /* ---------- 右下角小助手 ---------- */
    /** 换账号时清空对话，避免下一个人看到上一个人的提问 */
    resetAssistant() {
      this.assistant.messages = [];
      this.assistant.input = '';
      this.assistant.sending = false;
      this.assistant.open = false;
    },
    toggleAssistant() {
      this.assistant.open = !this.assistant.open;
      if (!this.assistant.open) {
        return;
      }
      this.$nextTick(() => {
        this.scrollAssistant();
        // 拖动过位置时，面板展开后如果超出视口就顶回来
        const el = document.querySelector('.asst');
        if (!el || this.asstPos.left === null) {
          return;
        }
        const rect = el.getBoundingClientRect();
        let { left, top } = this.asstPos;
        if (rect.top < 8) {
          top = 8;
        }
        const maxTop = Math.max(8, window.innerHeight - rect.height - 8);
        const maxLeft = Math.max(8, window.innerWidth - rect.width - 8);
        this.asstPos = {
          left: Math.min(maxLeft, Math.max(8, left)),
          top: Math.min(maxTop, Math.max(8, top))
        };
      });
    },
    /** 按住小人或标题栏都能拖走整个气泡，松手时没移动才算点击 */
    asstDragStart(e, fromDock) {
      if (e.button !== undefined && e.button !== 0) {
        return;
      }
      const el = document.querySelector('.asst');
      if (!el) {
        return;
      }
      const rect = el.getBoundingClientRect();
      this._asstDrag = {
        startX: e.clientX,
        startY: e.clientY,
        left: rect.left,
        top: rect.top,
        width: rect.width,
        height: rect.height,
        moved: false,
        fromDock: !!fromDock
      };
      this.asstPos = { left: rect.left, top: rect.top };
      window.addEventListener('mousemove', this.asstDragMove);
      window.addEventListener('mouseup', this.asstDragEnd);
      e.preventDefault();
    },
    asstDragMove(e) {
      const d = this._asstDrag;
      if (!d) {
        return;
      }
      const dx = e.clientX - d.startX;
      const dy = e.clientY - d.startY;
      if (Math.abs(dx) > 3 || Math.abs(dy) > 3) {
        d.moved = true;
      }
      const maxLeft = Math.max(8, window.innerWidth - d.width - 8);
      const maxTop = Math.max(8, window.innerHeight - d.height - 8);
      this.asstPos = {
        left: Math.min(maxLeft, Math.max(8, d.left + dx)),
        top: Math.min(maxTop, Math.max(8, d.top + dy))
      };
    },
    asstDragEnd() {
      const d = this._asstDrag;
      window.removeEventListener('mousemove', this.asstDragMove);
      window.removeEventListener('mouseup', this.asstDragEnd);
      this._asstDrag = null;
      if (d && d.fromDock && !d.moved) {
        this.toggleAssistant();
      }
    },
    /** 新消息进来后把对话区滚到底部 */
    scrollAssistant() {
      const el = document.querySelector('.asst-body');
      if (el) {
        el.scrollTop = el.scrollHeight;
      }
    },
    /** 点引用编号，复用资料原文抽屉 */
    openAssistantRef(r) {
      this.drawer.chunk = {
        docTitle: r.docTitle,
        deviceModel: r.deviceModel,
        pageNo: r.pageNo,
        content: r.content
      };
      this.drawer.visible = true;
    },
    /** 提问：有手册命中就给带引用的答案，没命中退到通用问答并标注没有引用 */
    async askAssistant(preset) {
      const q = (preset || this.assistant.input || '').trim();
      if (!q || this.assistant.sending) {
        return;
      }
      this.assistant.messages.push({ role: 'user', text: q });
      this.assistant.input = '';
      this.assistant.sending = true;
      this.$nextTick(() => this.scrollAssistant());
      try {
        const res = await api('POST', '/api/ai/chat', { question: q });
        this.assistant.messages.push({
          role: 'bot',
          text: res.answer || '暂时没有答案',
          refs: res.refs || [],
          note: res.mode === 'general'
            ? (res.note || '知识库未命中，以下为通用经验，未引用手册')
            : ''
        });
      } catch (e) {
        this.assistant.messages.push({ role: 'bot', text: '小助手开小差了：' + e.message });
      } finally {
        this.assistant.sending = false;
        this.$nextTick(() => this.scrollAssistant());
      }
    },

    /* ---------- 工单提醒 ---------- */
    async loadReminders() {
      if (!this.isEngineer) {
        return;
      }
      try {
        const data = await api('GET', '/api/reminders/mine');
        this.reminders = data.list || [];
        this.reminderUnread = data.unread || 0;
      } catch (e) {
        // 提醒是辅助信息，拉取失败不打断工单主流程
      }
    },
    /** 点提醒：标为已读并直接打开对应工单 */
    async openReminder(r) {
      if (r.status === 'UNREAD') {
        try {
          await api('POST', '/api/reminders/' + r.id + '/read');
          r.status = 'READ';
          this.reminderUnread = Math.max(0, this.reminderUnread - 1);
        } catch (e) {
          /* 标记失败也不影响查看工单 */
        }
      }
      this.openDetail({ id: r.ticketId });
    },
    /** 管理者催办：已接单只提醒接单工程师，未接单提醒全体工程师 */
    async doRemind() {
      if (!this.ticket) {
        return;
      }
      this.reminding = true;
      try {
        const res = await api('POST', '/api/tickets/' + this.ticket.id + '/remind', {});
        if (res.created === false) {
          ElMessage.warning(res.message || '短时间内不要重复提醒');
        } else {
          ElMessage.success(res.message || '已发送提醒');
        }
      } catch (e) {
        ElMessage.error(e.message);
      } finally {
        this.reminding = false;
      }
    },

    /* ---------- 统计看板 ---------- */
    async loadDashboard() {
      this.dashboardLoading = true;
      this.dashboardError = '';
      try {
        this.dashboard = await api('GET', '/api/stats/dashboard');
        // 对照矩阵、闭环、盲区各自请求，单个失败不影响其余图表
        try {
          this.verdict = await api('GET', '/api/stats/verdict-matrix');
        } catch (e) {
          this.verdict = { rows: [], match: 0, mismatch: 0, unknown: 0, total: 0, rate: 0 };
        }
        try {
          this.loop = await api('GET', '/api/stats/ai-loop');
        } catch (e) {
          this.loop = { nodes: [], links: [], matchCount: 0 };
        }
        try {
          this.blind = await api('GET', '/api/stats/blind-spots');
        } catch (e) {
          this.blind = { models: [], alarms: [], cells: [], totalBad: 0, totalJudge: 0 };
        }
        try {
          this.stage = await api('GET', '/api/stats/stage-duration');
        } catch (e) {
          this.stage = { stages: [], sample: 0 };
        }
        this.$nextTick(() => this.renderDashboardCharts());
      } catch (e) {
        this.dashboardError = e.message;
        ElMessage.error(e.message);
      } finally {
        this.dashboardLoading = false;
      }
    },

    /* ---------- 看板图表（ECharts，本地离线引入） ---------- */
    chartOf(refName) {
      const el = this.$refs[refName];
      if (!el || !window.echarts) return null;
      if (this._charts[refName]) {
        this._charts[refName].dispose();
      }
      const chart = window.echarts.init(el, null, { renderer: 'canvas' });
      this._charts[refName] = chart;
      return chart;
    },
    renderDashboardCharts() {
      if (!window.echarts) return;
      const palette = ['#8a5a2b', '#b3803a', '#a9743a', '#c08a2e', '#5f8296', '#9b7c5a', '#a9552f'];
      const axisColor = '#8a8f99';
      const splitColor = '#f0ece6';
      const d = this.dashboard || {};

      // 近 7 日趋势：折线 + 淡填充
      const trend = this.chartOf('trendChart');
      if (trend) {
        const days = (d.daily || []).map((x) => x.day.slice(5));
        const counts = (d.daily || []).map((x) => x.cnt);
        trend.setOption({
          color: palette,
          grid: { left: 38, right: 18, top: 18, bottom: 28 },
          tooltip: { trigger: 'axis', confine: true, axisPointer: { type: 'line' } },
          xAxis: {
            type: 'category', data: days, boundaryGap: false,
            axisLine: { lineStyle: { color: splitColor } },
            axisTick: { show: false },
            axisLabel: { color: axisColor, fontSize: 11 }
          },
          yAxis: {
            type: 'value', minInterval: 1,
            axisLabel: { color: axisColor, fontSize: 11 },
            splitLine: { lineStyle: { color: splitColor } }
          },
          series: [{
            type: 'line', data: counts, smooth: true, symbolSize: 6,
            lineStyle: { width: 2 },
            areaStyle: { color: 'rgba(138, 90, 43, 0.12)' },
            itemStyle: { color: '#8a5a2b' }
          }]
        });
      }

      // 工单态势：圆环（型号×状态）或玫瑰图，两种形态共用同一份聚合数据
      const model = this.chartOf('modelChart');
      if (model) {
        const models = (d.modelDist || []).map((x) => ({ name: x.name, value: x.cnt }));
        const statuses = [
          { name: '待接单', value: d.pending || 0, code: 'PENDING', itemStyle: { color: '#c08a2e' } },
          { name: '处理中', value: d.processing || 0, code: 'PROCESSING', itemStyle: { color: '#6b4a2f' } },
          { name: '已关闭', value: d.closed || 0, code: 'CLOSED', itemStyle: { color: '#b9b2a6' } }
        ].filter((x) => x.value > 0);
        const emptyGraphic = models.length ? [] : [{
          type: 'text', left: 'center', top: 'middle',
          style: { text: '暂无型号数据', fill: '#9aa0a6', fontSize: 12 }
        }];

        if (this.modelChartType === 'rose') {
          model.setOption({
            color: ['#6b4a2f', '#b3803a', '#c08a2e', '#8a6a4a', '#a9552f', '#5f8296', '#9b7c5a'],
            tooltip: {
              trigger: 'item', confine: true,
              formatter: (p) => p.name + '：' + p.value + ' 单（占 ' + p.percent + '%）\n点击进入该型号工单列表'
            },
            series: [{
              name: '设备型号',
              type: 'pie',
              roseType: 'radius',
              radius: ['20%', '66%'],
              center: ['50%', '46%'],
              itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 4 },
              label: { color: '#4a5058', fontSize: 11, formatter: '{b}  {c}' },
              labelLine: { length: 6, length2: 8, lineStyle: { color: '#d6dde1' } },
              emphasis: {
                scale: true, scaleSize: 10,
                itemStyle: { shadowBlur: 16, shadowColor: 'rgba(74, 50, 32, 0.24)' },
                label: { fontSize: 13, fontWeight: 600, color: '#2a1e13' }
              },
              data: models
            }],
            graphic: emptyGraphic
          });
          model.off('click');
          model.on('click', (p) => {
            if (p && p.name) this.drillToModel(p.name);
          });
        } else {
          model.setOption({
            color: ['#6b4a2f', '#b3803a', '#c9a878', '#8a6a4a', '#a9552f', '#5f8296', '#9b7c5a'],
            tooltip: {
              trigger: 'item', confine: true,
              formatter: (p) => p.seriesName + ' · ' + p.name + '：' + p.value + ' 单（' + p.percent + '%）\n点击进入对应工单列表'
            },
            title: {
              text: String(d.total || 0),
              subtext: '工单总数',
              left: 'center',
              top: '34%',
              textAlign: 'center',
              textStyle: { fontSize: 22, fontWeight: 600, color: '#2a1e13' },
              subtextStyle: { fontSize: 11, color: '#8a9096' }
            },
            series: [
              {
                name: '设备型号',
                type: 'pie',
                radius: ['56%', '76%'],
                center: ['50%', '44%'],
                avoidLabelOverlap: true,
                itemStyle: { borderColor: '#fff', borderWidth: 2 },
                label: { color: '#4a5058', fontSize: 11, formatter: '{b}  {c}' },
                labelLine: { length: 8, length2: 10, lineStyle: { color: '#d6dde1' } },
                emphasis: { scale: true, scaleSize: 6, itemStyle: { shadowBlur: 14, shadowColor: 'rgba(74, 50, 32, 0.2)' } },
                data: models
              },
              {
                name: '处理状态',
                type: 'pie',
                radius: ['32%', '50%'],
                center: ['50%', '44%'],
                label: { show: false },
                labelLine: { show: false },
                itemStyle: { borderColor: '#fff', borderWidth: 2 },
                emphasis: { scale: true, scaleSize: 5, itemStyle: { shadowBlur: 12, shadowColor: 'rgba(74, 50, 32, 0.2)' } },
                data: statuses
              }
            ],
            graphic: emptyGraphic
          });
          model.off('click');
          model.on('click', (p) => {
            if (!p || !p.name) return;
            if (p.seriesName === '设备型号') {
              this.drillToModel(p.name);
              return;
            }
            const hit = statuses.find((s) => s.name === p.name);
            if (hit) this.drillToStatus(hit.code);
          });
        }
      }

      // 高频报警码：横向条形
      const alarm = this.chartOf('alarmChart');
      if (alarm) {
        const list = (d.alarmTop || []).slice().reverse();
        alarm.setOption({
          color: palette,
          grid: { left: 66, right: 26, top: 12, bottom: 22 },
          tooltip: { trigger: 'axis', confine: true, axisPointer: { type: 'shadow' } },
          xAxis: {
            type: 'value', minInterval: 1,
            axisLabel: { color: axisColor, fontSize: 11 },
            splitLine: { lineStyle: { color: splitColor } }
          },
          yAxis: {
            type: 'category', data: list.map((x) => x.name),
            axisLine: { lineStyle: { color: splitColor } },
            axisTick: { show: false },
            axisLabel: { color: '#4a5058', fontSize: 11, fontFamily: 'Consolas, monospace' }
          },
          series: [{
            type: 'bar', data: list.map((x) => x.cnt), barWidth: 12,
            itemStyle: {
              borderRadius: [0, 6, 6, 0],
              // 最高的一根用琥珀色强调，其余统一主色，避免整片黄
              color: (p) => (p.value === Math.max.apply(null, list.map((x) => x.cnt)) ? '#c08a2e' : '#8a5a2b')
            },
            label: { show: true, position: 'right', color: axisColor, fontSize: 11 }
          }]
        });
      }

      // AI 建议采纳率：仪表盘（无人工判断时留空态，不做假数据）
      const gauge = this.chartOf('gaugeChart');
      if (gauge) {
        const hasData = d.confirmTotal > 0;
        const rate = hasData ? Number(d.suggestRate) || 0 : 0;
        gauge.setOption({
          series: [{
            type: 'gauge',
            startAngle: 212,
            endAngle: -32,
            min: 0,
            max: 100,
            radius: '90%',
            center: ['50%', '58%'],
            progress: {
              show: true,
              width: 14,
              roundCap: true,
              itemStyle: { color: rate >= 60 ? '#6b4a2f' : rate >= 40 ? '#c08a2e' : '#a9552f' }
            },
            axisLine: { lineStyle: { width: 14, color: [[1, '#f0e8dc']] } },
            pointer: { show: false },
            axisTick: { show: false },
            splitLine: { show: false },
            axisLabel: { show: false },
            anchor: { show: false },
            title: {
              offsetCenter: [0, '42%'],
              fontSize: 12,
              color: '#8a9096'
            },
            detail: {
              valueAnimation: true,
              offsetCenter: [0, '6%'],
              fontSize: 30,
              fontWeight: 600,
              color: hasData ? '#2a1e13' : '#b9bfc4',
              formatter: () => (hasData ? rate + '%' : '—')
            },
            data: [{
              value: rate,
              name: hasData
                ? '共 ' + d.confirmTotal + ' 条判断，' + d.matchCount + ' 条判定符合'
                : '还没有工程师判断过 AI 建议'
            }]
          }]
        });
      }

      // 故障知识图谱：用同一份归因数据构图，型号→报警码→根因
      const graph = this.chartOf('graphChart');
      if (graph) {
        const sk = d.sankey || { nodes: [], links: [] };
        const links = sk.links || [];
        const nodes = sk.nodes || [];
        if (links.length && nodes.length) {
          // 只作为 source 出现的为型号层，只作为 target 的是根因层，两头都出现的为报警码层
          const asSource = new Set(links.map((l) => l.source));
          const asTarget = new Set(links.map((l) => l.target));
          const weight = {};
          links.forEach((l) => {
            weight[l.source] = (weight[l.source] || 0) + l.value;
            weight[l.target] = (weight[l.target] || 0) + l.value;
          });
          const graphNodes = nodes.map((n) => {
            const isModel = asSource.has(n.name) && !asTarget.has(n.name);
            const isCause = asTarget.has(n.name) && !asSource.has(n.name);
            return {
              name: n.name,
              value: weight[n.name] || 1,
              category: isModel ? 0 : isCause ? 2 : 1,
              symbolSize: isModel ? 34 : isCause ? 26 : 18 + Math.min(10, (weight[n.name] || 1) * 1.2)
            };
          });
          // 固定三列布局：型号 / 报警码 / 根因，避免力导向在窄面板里甩出边界
          const columns = [[], [], []];
          graphNodes.forEach((n) => columns[n.category].push(n));
          columns.forEach((arr, ci) => {
            const step = 236 / (arr.length + 1);
            arr.forEach((n, i) => {
              n.x = 120 + ci * 370;
              n.y = 34 + step * (i + 1);
            });
          });
          graph.setOption({
            tooltip: {
              trigger: 'item', confine: true,
              formatter: (p) => (p.dataType === 'edge'
                ? p.data.source + ' → ' + p.data.target + '：' + p.data.value + ' 单'
                : p.name + '：关联 ' + p.value + ' 单')
            },
            legend: [{
              bottom: 0, icon: 'circle', itemWidth: 8, itemHeight: 8,
              textStyle: { fontSize: 11, color: axisColor },
              data: ['设备型号', '报警码', '根因分类']
            }],
            color: ['#6b4a2f', '#c08a2e', '#4a6d8c'],
            series: [{
              type: 'graph',
              layout: 'none',
              roam: true,
              draggable: true,
              categories: [{ name: '设备型号' }, { name: '报警码' }, { name: '根因分类' }],
              top: 18,
              bottom: 32,
              left: 70,
              right: 180,
              label: { show: true, position: 'right', fontSize: 11, color: '#4a5058', distance: 6 },
              labelLayout: { hideOverlap: true },
              itemStyle: { borderColor: '#fff', borderWidth: 2, shadowBlur: 8, shadowColor: 'rgba(74, 50, 32, 0.14)' },
              lineStyle: { color: 'source', opacity: 0.32, curveness: 0.12, width: 1.4 },
              emphasis: { focus: 'adjacency', lineStyle: { width: 2.6, opacity: 0.82 } },
              data: graphNodes,
              links: links
            }]
          });
        } else {
          graph.setOption({
            graphic: [{
              type: 'text', left: 'center', top: 'middle',
              style: { text: '还没有可归因的关单数据', fill: '#9aa0a6', fontSize: 12 }
            }]
          });
        }
      }

      // AI 建议 × 工程师结论 对照矩阵：按型号堆叠符合/不符合/无法判断，折线为采纳率
      const verdict = this.chartOf('verdictChart');
      if (verdict) {
        const v = this.verdict || { rows: [] };
        const rows = (v.rows || []).slice().reverse();
        if (!rows.length) {
          verdict.setOption({
            graphic: [{
              type: 'text', left: 'center', top: 'middle',
              style: { text: '还没有人工判断记录，先在工单详情里标记建议是否符合', fill: '#9aa0a6', fontSize: 12 }
            }]
          });
        } else {
          verdict.setOption({
            color: ['#6b4a2f', '#a9552f', '#cfc4b4'],
            grid: { left: 108, right: 40, top: 30, bottom: 16 },
            tooltip: {
              trigger: 'axis', confine: true, axisPointer: { type: 'shadow' },
              formatter: (ps) => {
                const row = rows.find((r) => r.model === ps[0].name) || {};
                const lines = [ps[0].name + '：共 ' + (row.total || 0) + ' 条判断，采纳率 ' + (row.rate || 0) + '%'];
                ps.forEach((p) => lines.push(p.marker + p.seriesName + ' ' + p.value + ' 条'));
                lines.push('点击进入该型号工单列表');
                return lines.join('\n');
              }
            },
            legend: {
              top: 0, left: 'center', icon: 'roundRect', itemWidth: 10, itemHeight: 8,
              textStyle: { fontSize: 11, color: axisColor },
              data: ['符合', '不符合', '无法判断']
            },
            xAxis: {
              type: 'value', minInterval: 1,
              axisLabel: { color: axisColor, fontSize: 11 },
              splitLine: { lineStyle: { color: splitColor } }
            },
            yAxis: {
              type: 'category', data: rows.map((r) => r.model),
              axisLine: { lineStyle: { color: splitColor } },
              axisTick: { show: false },
              axisLabel: {
                fontSize: 11,
                formatter: (name) => {
                  const row = rows.find((r) => r.model === name) || {};
                  return '{n|' + name + '}\n{r|采纳 ' + (row.rate || 0) + '%}';
                },
                rich: {
                  n: { color: '#3a2c1e', fontSize: 11.5, fontWeight: 600, lineHeight: 16 },
                  r: { color: '#a9743a', fontSize: 10.5, lineHeight: 15 }
                }
              }
            },
            series: [
              {
                name: '符合', type: 'bar', stack: 'verdict', barWidth: 16,
                itemStyle: { color: '#6b4a2f' },
                data: rows.map((r) => r.match)
              },
              {
                name: '不符合', type: 'bar', stack: 'verdict',
                itemStyle: { color: '#a9552f' },
                data: rows.map((r) => r.mismatch)
              },
              {
                name: '无法判断', type: 'bar', stack: 'verdict',
                itemStyle: { color: '#cfc4b4', borderRadius: [0, 4, 4, 0] },
                label: {
                  show: true, position: 'right', fontSize: 11, color: '#8a9096',
                  formatter: (p) => {
                    const row = rows[p.dataIndex] || {};
                    return '共 ' + (row.total || 0) + ' 条';
                  }
                },
                data: rows.map((r) => r.unknown)
              }
            ]
          });
          verdict.off('click');
          verdict.on('click', (p) => {
            if (p && p.name) this.drillToModel(p.name);
          });
        }
      }

      // 知识盲区热力图：型号 × 报警码 的不成立条数，颜色越深越该补资料
      const blind = this.chartOf('blindChart');
      if (blind) {
        const b = this.blind || {};
        const models = b.models || [];
        const alarms = b.alarms || [];
        const cells = (b.cells || []).map((c) => [c[0], c[1], c[2], c[3]]);
        if (!models.length || !alarms.length) {
          blind.setOption({
            graphic: [{
              type: 'text', left: 'center', top: 'middle',
              style: { text: '还没有人工判断记录，暂时看不出盲区', fill: '#9aa0a6', fontSize: 12 }
            }]
          });
        } else {
          let maxBad = 1;
          cells.forEach((c) => {
            if (c[2] > maxBad) maxBad = c[2];
          });
          blind.setOption({
            grid: { left: 104, right: 30, top: 30, bottom: 60 },
            tooltip: {
              confine: true,
              formatter: (p) => alarms[p.value[0]] + ' · ' + models[p.value[1]]
                + '\n不成立 ' + p.value[2] + ' 条 / 共判断 ' + p.value[3] + ' 条\n点击进入该型号工单'
            },
            xAxis: {
              type: 'category', data: alarms, name: '报警码', nameGap: 26,
              nameTextStyle: { color: '#9aa3a9', fontSize: 10.5 },
              splitArea: { show: true, areaStyle: { color: ['#fdfbf7', '#faf5ee'] } },
              axisLabel: { color: '#4a5058', fontSize: 11, fontFamily: 'Consolas, monospace' },
              axisLine: { lineStyle: { color: splitColor } },
              axisTick: { show: false }
            },
            yAxis: {
              type: 'category', data: models, name: '设备型号', nameGap: 12,
              nameTextStyle: { color: '#9aa3a9', fontSize: 10.5 },
              splitArea: { show: true, areaStyle: { color: ['#fdfbf7', '#faf5ee'] } },
              axisLabel: { color: '#4a5058', fontSize: 11 },
              axisLine: { lineStyle: { color: splitColor } },
              axisTick: { show: false }
            },
            visualMap: {
              min: 0, max: Math.max(4, maxBad), calculable: false,
              orient: 'horizontal', left: 'center', bottom: 4,
              itemWidth: 10, itemHeight: 90,
              text: ['多', '少'],
              textStyle: { fontSize: 10, color: axisColor },
              inRange: { color: ['#fdf8f1', '#f3e3cc', '#e3c8a4', '#c9a878', '#a9743a'] }
            },
            series: [{
              type: 'heatmap',
              data: cells,
              label: {
                show: true, fontSize: 12, color: '#5a4632',
                formatter: (p) => (p.value[3] ? p.value[2] + ' / ' + p.value[3] : '·')
              },
              itemStyle: { borderColor: '#fff', borderWidth: 3, borderRadius: 5 },
              emphasis: { itemStyle: { shadowBlur: 10, shadowColor: 'rgba(74, 50, 32, 0.3)' } }
            }]
          });
          blind.off('click');
          blind.on('click', (p) => {
            if (p && p.value && models[p.value[1]]) {
              this.drillToModel(models[p.value[1]]);
            }
          });
        }
      }

      // 阶段耗时瀑布：等待受理 → 诊断处理 依次累加，末端是全流程；三角标出 P90
      const stageChart = this.chartOf('stageChart');
      if (stageChart) {
        const st = this.stage || { stages: [], sample: 0 };
        const stages = st.stages || [];
        const pick = (key) => stages.find((s) => s.key === key) || { median: 0, p90: 0, avg: 0, desc: '' };
        const wait = pick('wait');
        const handle = pick('handle');
        const all = pick('total');
        if (!st.sample) {
          stageChart.setOption({
            graphic: [{
              type: 'text', left: 'center', top: 'middle',
              style: { text: '还没有接单、关单时间齐全的已关单工单', fill: '#9aa0a6', fontSize: 12 }
            }]
          });
        } else {
          const names = ['等待受理', '诊断处理', '全流程'];
          // 堆叠出瀑布：透明基线把第二段顶到第一段末尾，第三根独立显示全流程
          const base = [0, wait.median, 0];
          const p90 = [[0, wait.p90], [1, wait.p90 + handle.p90], [2, all.p90]];
          stageChart.setOption({
            grid: { left: 46, right: 22, top: 36, bottom: 26 },
            legend: {
              top: 2, left: 'center', icon: 'roundRect', itemWidth: 10, itemHeight: 8,
              textStyle: { fontSize: 11, color: axisColor },
              data: ['中位耗时', 'P90']
            },
            tooltip: {
              trigger: 'axis', confine: true, axisPointer: { type: 'shadow' },
              formatter: (ps) => {
                const hit = ps.find((p) => p.seriesName === '中位耗时') || ps[0];
                const s = stages[hit.dataIndex] || { median: 0, p90: 0, avg: 0, desc: '' };
                return names[hit.dataIndex] + '（' + (s.desc || '') + '）\n中位 ' + this.fmtMinutes(s.median)
                  + '\nP90 ' + this.fmtMinutes(s.p90)
                  + '\n均值 ' + this.fmtMinutes(s.avg);
              }
            },
            xAxis: {
              type: 'category', data: names,
              axisLine: { lineStyle: { color: splitColor } },
              axisTick: { show: false },
              axisLabel: { color: '#4a5058', fontSize: 11.5 }
            },
            yAxis: {
              type: 'value', name: '分钟', nameGap: 14,
              nameTextStyle: { color: '#9aa3a9', fontSize: 10.5 },
              axisLabel: { color: axisColor, fontSize: 11 },
              splitLine: { lineStyle: { color: splitColor } },
              max: Math.ceil(Math.max(all.p90, all.median, 1) * 1.18)
            },
            series: [
              {
                name: '基线', type: 'bar', stack: 'stage', silent: true,
                itemStyle: { color: 'transparent' },
                emphasis: { disabled: true },
                data: base
              },
              {
                name: '中位耗时', type: 'bar', stack: 'stage', barWidth: 48,
                itemStyle: { color: '#c08a2e', borderRadius: [4, 4, 0, 0] },
                label: {
                  show: true, position: 'right', color: '#5a4632', fontSize: 11,
                  formatter: (p) => this.fmtMinutes(p.value)
                },
                data: [
                  { value: wait.median, itemStyle: { color: '#c08a2e' } },
                  { value: handle.median, itemStyle: { color: '#6b4a2f' } },
                  { value: all.median, itemStyle: { color: '#9aa3a9' } }
                ]
              },
              {
                name: 'P90', type: 'scatter', symbol: 'triangle', symbolSize: 9,
                itemStyle: { color: '#a9552f' },
                data: p90
              }
            ]
          });
        }
      }
    },
    resizeCharts() {
      Object.keys(this._charts || {}).forEach((k) => {
        if (this._charts[k]) this._charts[k].resize();
      });
    },

    /* ---------- 现场照片 ---------- */
    pickPhoto() {
      if (this.$refs.photoInput) this.$refs.photoInput.click();
    },
    async uploadPhoto(e) {
      const file = e.target.files && e.target.files[0];
      if (!file) return;
      if (file.size > 5 * 1024 * 1024) {
        ElMessage.error('图片不能超过 5MB');
        e.target.value = '';
        return;
      }
      this.uploading = true;
      try {
        const fd = new FormData();
        fd.append('file', file);
        const token = localStorage.getItem('workorder_token');
        const res = await fetch('/api/tickets/' + this.ticket.id + '/images', {
          method: 'POST',
          headers: token ? { 'X-Token': token } : {},
          body: fd
        });
        const json = await res.json();
        if (json.code !== 200) {
          throw new Error(json.msg || '上传失败');
        }
        this.images = json.data || [];
        ElMessage.success('现场照片已上传');
      } catch (err) {
        ElMessage.error(err.message || '上传失败，请稍后重试');
      } finally {
        this.uploading = false;
        e.target.value = '';
      }
    },

    /** 工程师可删本单任意照片，客户只能删自己上传的 */
    canDeleteImage(img) {
      if (this.isEngineer) {
        return true;
      }
      return !!(img && img.uploaderId && this.user && img.uploaderId === this.user.id);
    },
    async removeImage(img) {
      try {
        await ElMessageBox.confirm('删除后不可恢复，确认删除这张照片？', '删除照片', {
          confirmButtonText: '删除',
          cancelButtonText: '取消',
          type: 'warning'
        });
      } catch (e) {
        return;
      }
      try {
        this.images = await api('DELETE', '/api/tickets/' + this.ticket.id + '/images/' + img.id);
        ElMessage.success('照片已删除');
      } catch (e) {
        ElMessage.error(e.message);
      }
    },

    /* ---------- 知识库管理员：案例审核 ---------- */
    caseStatusText(s) {
      return { PENDING: '待审核', PUBLISHED: '已发布', REJECTED: '已驳回', ARCHIVED: '已下架' }[s] || s;
    },
    reviewLogText(log) {
      if (log.action === 'PUBLISH') return log.fromStatus === 'PENDING' ? '通过并发布' : '重新发布';
      if (log.action === 'REJECT') return '驳回';
      if (log.action === 'UNPUBLISH') return '下架';
      return log.action;
    },
    async loadKbAdmin() {
      this.kbAdminLoading = true;
      this.kbAdminError = '';
      try {
        const params = [];
        if (this.kbAdminFilter.status) params.push('status=' + encodeURIComponent(this.kbAdminFilter.status));
        if (this.kbAdminFilter.model) params.push('model=' + encodeURIComponent(this.kbAdminFilter.model));
        const qs = params.length ? '?' + params.join('&') : '';
        this.kbAdmin = await api('GET', '/api/kb/admin/cases' + qs);
      } catch (e) {
        this.kbAdminError = e.message;
        ElMessage.error(e.message);
      } finally {
        this.kbAdminLoading = false;
      }
    },
    async doReview(c, action) {
      let note = '';
      if (action === 'PUBLISH') {
        try {
          await ElMessageBox.confirm('确认通过并发布该案例？发布后工程师可在历史案例中检索到。', '发布案例', {
            confirmButtonText: '通过并发布',
            cancelButtonText: '取消',
            type: 'success'
          });
        } catch (e) {
          return;
        }
      } else {
        const label = action === 'REJECT' ? '驳回' : '下架';
        try {
          const res = await ElMessageBox.prompt(
              action === 'REJECT' ? '请填写驳回原因' : '请填写下架原因',
              label + '案例',
              {
                confirmButtonText: label,
                cancelButtonText: '取消',
                inputPlaceholder: action === 'REJECT' ? '例如：根因描述不清，请补充验证过程' : '例如：已被新版手册流程替代',
                inputValidator: v => (v && v.trim()) ? true : '请填写原因'
              });
          note = res.value.trim();
        } catch (e) {
          return;
        }
      }
      try {
        await api('POST', '/api/kb/admin/cases/' + c.id + '/review', { action: action, note: note });
        ElMessage.success(action === 'PUBLISH' ? '案例已发布' : action === 'REJECT' ? '案例已驳回' : '案例已下架');
        await this.loadKbAdmin();
      } catch (e) {
        ElMessage.error(e.message);
      }
    },

    /* ---------- 知识库 ---------- */
    async loadKb() {
      this.kbLoading = true;
      this.kbError = '';
      this.expandedChunkId = null;
      try {
        const params = [];
        if (this.kbForm.model) params.push('model=' + encodeURIComponent(this.kbForm.model));
        if (this.kbForm.keyword) params.push('keyword=' + encodeURIComponent(this.kbForm.keyword));
        const qs = params.length ? '?' + params.join('&') : '';
        this.kbList = await api('GET', '/api/kb/search' + qs);
        if (this.isEngineer || this.isKbAdmin) {
          const caseQs = this.kbForm.model ? '?model=' + encodeURIComponent(this.kbForm.model) : '';
          this.kbCases = await api('GET', '/api/kb/cases' + caseQs);
        } else {
          this.kbCases = [];
        }
      } catch (e) {
        this.kbError = e.message;
        ElMessage.error(e.message);
      } finally {
        this.kbLoading = false;
      }
    },
    openChunk(chunk) {
      this.drawer.chunk = chunk;
      this.drawer.visible = true;
    },
    /** 外部检索：按型号与报警码在公开站点搜索，新窗口打开 */
    openExternal(kind, keyword) {
      const q = encodeURIComponent((keyword || '').trim());
      const url = kind === 'video'
          ? 'https://search.bilibili.com/all?keyword=' + q
          : 'https://www.baidu.com/s?wd=' + q;
      window.open(url, '_blank', 'noopener');
    },
    /** 卡片内展开/收起，只影响当前这一张，不做浮层 */
    toggleChunk(id) {
      this.expandedChunkId = this.expandedChunkId === id ? null : id;
    },
    /** 先转义再拼高亮，避免资料内容里的尖括号被当成标签执行 */
    escapeHtml(text) {
      return String(text == null ? '' : text)
          .replace(/&/g, '&amp;')
          .replace(/</g, '&lt;')
          .replace(/>/g, '&gt;')
          .replace(/"/g, '&quot;');
    },
    /** 命中关键词用 <mark> 标出，检索词为空时原样输出 */
    highlight(text) {
      const safe = this.escapeHtml(text);
      const kw = (this.kbForm.keyword || '').trim();
      if (!kw) return safe;
      const pattern = kw.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      return safe.replace(new RegExp('(' + pattern + ')', 'gi'), '<mark>$1</mark>');
    }
  }
}).use(ElementPlus, { locale: ElementPlusLocaleZhCn }).mount('#app');
