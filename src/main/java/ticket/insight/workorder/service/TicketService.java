package ticket.insight.workorder.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import ticket.insight.workorder.common.BusinessException;
import ticket.insight.workorder.entity.ConfirmRecord;
import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.SysUser;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.mapper.KbMapper;
import ticket.insight.workorder.mapper.RecordMapper;
import ticket.insight.workorder.mapper.SysUserMapper;
import ticket.insight.workorder.mapper.TicketMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** 工单业务流程：创建、接单、人工确认、关单沉淀案例、统计 */
@Service
public class TicketService {

    /** 工单号尾号，解决同一秒内连续建单导致唯一键冲突 */
    private static final AtomicInteger NO_SEQ = new AtomicInteger(0);

    @Autowired
    private TicketMapper ticketMapper;
    @Autowired
    private RecordMapper recordMapper;
    @Autowired
    private KbMapper kbMapper;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private AiService aiService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ImageService imageService;

    /** 列表分页：同时返回当前页数据与筛选结果总数 */
    public Map<String, Object> list(String status, String keyword, Long customerId, Long engineerId,
                                    int page, int pageSize) {
        if (page < 1) {
            page = 1;
        }
        if (pageSize < 1 || pageSize > 100) {
            pageSize = 10;
        }
        int offset = (page - 1) * pageSize;
        String s = emptyToNull(status);
        String k = emptyToNull(keyword);
        List<Ticket> rows = ticketMapper.list(s, k, customerId, engineerId, offset, pageSize);
        long total = ticketMapper.count(s, k, customerId, engineerId);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("list", rows);
        result.put("total", total);
        result.put("page", page);
        result.put("pageSize", pageSize);
        return result;
    }


    /**
     * 工单详情。
     * viewerId 是可选的查看人：只有确认是工程师时才返回相似历史工单，
     * 避免客户越权看到别的客户的维修记录（客户视角取不到这个字段）。
     */
    public Map<String, Object> detail(Long id, Long viewerId) {
        Ticket ticket = ticketMapper.findById(id);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        SysUser viewer = viewerId == null ? null : sysUserMapper.findById(viewerId);
        if (viewer == null) {
            throw new BusinessException(401, "登录状态无效，请重新登录");
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("ticket", ticket);
        // 现场照片属于工单基本信息，客户、派单员、管理者都可以看到，仅用于查看与佐证
        result.put("images", imageService.list(id));
        if ("CUSTOMER".equals(viewer.getRole())) {
            // 客户只能查看自己提交的工单，且不下发内部判断记录、AI 留痕和相似案例
            if (ticket.getCustomerId() == null || !ticket.getCustomerId().equals(viewer.getId())) {
                throw new BusinessException(403, "无权查看该工单");
            }
            return result;
        }
        if ("DISPATCHER".equals(viewer.getRole()) || "MANAGER".equals(viewer.getRole())) {
            // 派单员用于派单、企业管理者用于只读监督，都只看工单基本信息，不下发内部判断记录、AI 留痕和相似案例
            return result;
        }
        if (!"ENGINEER".equals(viewer.getRole())) {
            throw new BusinessException(403, "当前角色无权查看工单详情");
        }
        result.put("confirms", recordMapper.listConfirm(id));
        // AI 调用留痕，供详情页展示"每次调用用了哪个模型、耗时多少、返回了什么"
        result.put("aiLogs", recordMapper.listAiLog(id));
        result.put("similar", similarCases(ticket, viewerId));
        // 高风险且未核实时不返回历史诊断，避免绕过安全门禁展示旧建议
        if (!("HIGH".equals(ticket.getRiskLevel())
                && (ticket.getRiskVerified() == null || ticket.getRiskVerified() == 0))) {
            Map<String, Object> diagnosis = readDiagnosis(ticket);
            if (diagnosis != null) {
                result.put("diagnosis", diagnosis);
            }
        }
        return result;
    }

    /** 解析已持久化的诊断结果，历史数据或格式损坏时忽略 */
    private Map<String, Object> readDiagnosis(Ticket ticket) {
        String json = ticket.getDiagnosisJson();
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, LinkedHashMap.class);
        } catch (Exception e) {
            return null;
        }
    }

    /** 相似历史工单：只有工程师能看，按型号、报警码、症状文本匹配，取前 3 条 */
    private List<Map<String, Object>> similarCases(Ticket ticket, Long viewerId) {
        List<Map<String, Object>> empty = new ArrayList<Map<String, Object>>();
        if (viewerId == null) {
            return empty;
        }
        SysUser viewer = sysUserMapper.findById(viewerId);
        if (viewer == null || !"ENGINEER".equals(viewer.getRole())) {
            return empty;
        }
        List<KbCase> cases = kbMapper.listCase(null);
        String desc = ticket.getRawDesc() == null ? "" : ticket.getRawDesc();

        List<Object[]> scored = new ArrayList<Object[]>();
        for (KbCase c : cases) {
            // 把自己关单时沉淀的那条案例排除掉，否则每条工单都会"匹配到自己"
            if (c.getSourceTicketId() != null && c.getSourceTicketId().equals(ticket.getId())) {
                continue;
            }
            String text = safe(c.getSymptom()) + safe(c.getCause()) + safe(c.getSolution());
            List<String> tags = new ArrayList<String>();
            double s = 0;
            boolean related = false;

            String model = ticket.getDeviceModel();
            if (model != null && !"通用".equals(model) && model.equalsIgnoreCase(c.getDeviceModel())) {
                s += 2.0;
                tags.add("同型号");
            }
            String alarm = ticket.getAlarmCode();
            if (alarm != null && !alarm.isEmpty() && text.contains(alarm)) {
                s += 1.5;
                tags.add("同报警码");
                related = true;
            }
            double dice = bigramDice(desc, safe(c.getSymptom()));
            s += 2.0 * dice;
            if (dice >= 0.2) {
                tags.add("症状相近");
                related = true;
            }
            // 型号只是加权，不作准入：同一台机器可能出完全不同的毛病，
            // 只有当症状文本或报警码也对得上时才算"相似"
            if (related && s >= 1.2) {
                scored.add(new Object[]{c, s, tags});
            }
        }
        scored.sort(new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return Double.compare((Double) b[1], (Double) a[1]);
            }
        });

        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < scored.size() && i < 3; i++) {
            KbCase c = (KbCase) scored.get(i)[0];
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", c.getId());
            m.put("ticketNo", sourceTicketNo(c.getSourceTicketId()));
            m.put("deviceModel", c.getDeviceModel());
            m.put("symptom", c.getSymptom());
            m.put("cause", c.getCause());
            m.put("solution", c.getSolution());
            m.put("createTime", c.getCreateTime());
            m.put("tags", scored.get(i)[2]);
            list.add(m);
        }
        return list;
    }

    /** 二字片段集合的 Dice 系数，中文短文本比编辑距离更能反映“说的是同一类毛病” */
    double bigramDice(String a, String b) {
        Set<String> sa = bigrams(a);
        Set<String> sb = bigrams(b);
        if (sa.isEmpty() || sb.isEmpty()) {
            return 0;
        }
        int inter = 0;
        for (String s : sa) {
            if (sb.contains(s)) {
                inter++;
            }
        }
        return 2.0 * inter / (sa.size() + sb.size());
    }

    Set<String> bigrams(String text) {
        Set<String> set = new HashSet<String>();
        String clean = text == null ? "" : text.replaceAll("[^\\u4e00-\\u9fa5A-Za-z0-9]", "");
        for (int i = 0; i + 1 < clean.length(); i++) {
            set.add(clean.substring(i, i + 2));
        }
        return set;
    }

    private String sourceTicketNo(Long sourceTicketId) {
        if (sourceTicketId == null) {
            return "—";
        }
        Ticket t = ticketMapper.findById(sourceTicketId);
        return t == null ? "—" : t.getTicketNo();
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    public Ticket create(Long customerId, String rawDesc, String deviceModel, String alarmCode) {
        if (rawDesc == null || rawDesc.trim().isEmpty()) {
            throw new RuntimeException("请填写故障描述");
        }
        if (rawDesc.trim().length() > 2000) {
            throw new RuntimeException("故障描述最多 2000 字");
        }
        if (deviceModel != null && deviceModel.trim().length() > 50) {
            throw new RuntimeException("设备型号最多 50 字");
        }
        if (alarmCode != null && alarmCode.trim().length() > 30) {
            throw new RuntimeException("报警码最多 30 字");
        }
        Ticket ticket = new Ticket();
        ticket.setTicketNo(buildTicketNo());
        ticket.setCustomerId(customerId);
        ticket.setRawDesc(rawDesc.trim());
        ticket.setDeviceModel(emptyToNull(deviceModel));
        ticket.setAlarmCode(emptyToNull(alarmCode));
        // 受理时先跑规则引擎：高风险在提交阶段就标出，不依赖模型是否调用
        String hitWord = aiService.matchRiskWord(rawDesc.trim());
        if (hitWord != null) {
            ticket.setRiskLevel("HIGH");
            ticket.setRiskReason("规则命中高风险关键词：" + hitWord);
        } else {
            ticket.setRiskLevel("LOW");
            ticket.setRiskReason("");
        }
        ticketMapper.insert(ticket);
        return ticketMapper.findById(ticket.getId());
    }

    /** 工程师复核高风险：确认属于历史描述或已停机后收起警示，可撤销 */
    public Ticket verifyRisk(Long id, boolean verified, String note) {
        Ticket ticket = ticketMapper.findById(id);
        if (ticket == null) {
            throw new RuntimeException("工单不存在");
        }
        if (!"HIGH".equals(ticket.getRiskLevel())) {
            throw new RuntimeException("该工单当前不是高风险，无需核实");
        }
        String n = null;
        if (verified) {
            n = (note == null || note.trim().isEmpty())
                    ? "工程师复核后确认处置措施到位，当前无安全风险"
                    : note.trim();
            if (n.length() > 200) {
                n = n.substring(0, 200);
            }
        }
        ticketMapper.updateRiskVerify(id, verified ? 1 : 0, n);
        return ticketMapper.findById(id);
    }

    /** 接单：校验角色，并用状态条件防止重复接单 */
    public Ticket claim(Long ticketId, Long engineerId) {
        SysUser user = sysUserMapper.findById(engineerId);
        if (user == null || !"ENGINEER".equals(user.getRole())) {
            throw new RuntimeException("只有售后工程师可以接单");
        }
        int rows = ticketMapper.claim(ticketId, engineerId);
        if (rows == 0) {
            throw new RuntimeException("该工单已被接单或状态不允许接单");
        }
        return ticketMapper.findById(ticketId);
    }

    /** 派单：派单员把待接单工单指派给售后工程师 */
    public Ticket dispatch(Long ticketId, Long engineerId) {
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        SysUser engineer = engineerId == null ? null : sysUserMapper.findById(engineerId);
        if (engineer == null || !"ENGINEER".equals(engineer.getRole())) {
            throw new BusinessException(400, "请选择有效的售后工程师");
        }
        if ("CLOSED".equals(ticket.getStatus())) {
            throw new BusinessException(400, "该工单已关闭，不能派单");
        }
        if (!"PENDING".equals(ticket.getStatus())) {
            throw new BusinessException(400, "只有待接单工单可以派单");
        }
        int rows = ticketMapper.dispatch(ticketId, engineerId);
        if (rows == 0) {
            throw new BusinessException(400, "工单状态已变化，请刷新后重试");
        }
        return ticketMapper.findById(ticketId);
    }

    /** 人工确认：记录工程师对每条 AI 候选原因的判断 */
    public void confirm(Long ticketId, String causeText, String verdict, Long engineerId) {
        if (causeText == null || causeText.trim().isEmpty()) {
            throw new RuntimeException("候选原因不能为空");
        }
        if (causeText.trim().length() > 300) {
            throw new RuntimeException("候选原因过长，最多 300 字");
        }
        if (!Arrays.asList("MATCH", "MISMATCH", "UNKNOWN").contains(verdict)) {
            throw new RuntimeException("判断结果取值不合法");
        }
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (ticket.getEngineerId() == null || !ticket.getEngineerId().equals(engineerId)) {
            throw new BusinessException(403, "只有接单工程师可以判断建议，请先接单");
        }
        if (!"PROCESSING".equals(ticket.getStatus())) {
            throw new BusinessException(400, "只有处理中的工单可以判断建议");
        }
        ConfirmRecord record = new ConfirmRecord();
        record.setTicketId(ticketId);
        record.setCauseText(causeText.trim());
        record.setVerdict(verdict);
        record.setEngineerId(engineerId);
        // 同一条原因重复判断视为改判：更新原记录，避免同一结论被重复计入采纳率
        if (recordMapper.countByCause(ticketId, record.getCauseText()) > 0) {
            recordMapper.updateConfirm(ticketId, record.getCauseText(), verdict, engineerId);
        } else {
            recordMapper.insertConfirm(record);
        }
    }

    /** 关单：必须填写根因与措施；同时把本次维修沉淀为案例卡（两条写操作放在同一事务里） */
    @Transactional
    public Ticket finish(Long ticketId, String rootCause, String solution, Long engineerId) {
        if (rootCause == null || rootCause.trim().isEmpty()
                || solution == null || solution.trim().isEmpty()) {
            throw new RuntimeException("根因与处理措施都必须填写");
        }
        if (rootCause.trim().length() > 500 || solution.trim().length() > 500) {
            throw new RuntimeException("根因与处理措施各最多 500 字");
        }
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if ("CLOSED".equals(ticket.getStatus())) {
            throw new BusinessException(400, "该工单已关闭");
        }
        if (!"PROCESSING".equals(ticket.getStatus())) {
            throw new BusinessException(400, "只有处理中的工单可以关单，请先接单");
        }
        if (ticket.getEngineerId() == null || !ticket.getEngineerId().equals(engineerId)) {
            throw new BusinessException(403, "只有接单工程师可以关闭该工单");
        }
        ticketMapper.finish(ticketId, rootCause.trim(), solution.trim());

        // 案例沉淀：症状取型号 + 报警码 + 描述前 40 字
        String symptom = buildSymptom(ticket);
        KbCase kbCase = new KbCase();
        kbCase.setDeviceModel(ticket.getDeviceModel() == null ? "通用" : ticket.getDeviceModel());
        kbCase.setSymptom(symptom);
        kbCase.setCause(rootCause.trim());
        kbCase.setSolution(solution.trim());
        kbCase.setSourceTicketId(ticketId);
        kbMapper.insertCase(kbCase);

        return ticketMapper.findById(ticketId);
    }

    public Map<String, Object> overview() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("total", ticketMapper.countAll());
        map.put("pending", ticketMapper.countByStatus("PENDING"));
        map.put("processing", ticketMapper.countByStatus("PROCESSING"));
        map.put("closed", ticketMapper.countByStatus("CLOSED"));
        Double avg = ticketMapper.avgHandleHours();
        map.put("avgHours", avg == null ? 0 : Math.round(avg * 10) / 10.0);

        // 建议采纳率：工程师判定为“符合”的条数 / 总判断条数，没有判断记录时为 0
        int confirmTotal = recordMapper.countConfirm();
        int matchCount = recordMapper.countMatch();
        map.put("confirmTotal", confirmTotal);
        map.put("matchCount", matchCount);
        map.put("suggestRate", confirmTotal == 0 ? 0
                : Math.round(matchCount * 1000.0 / confirmTotal) / 10.0);
        return map;
    }

    /**
     * AI 建议 × 工程师结论 对照矩阵：按型号汇总“符合 / 不符合 / 无法判断”的条数。
     * 数据全部来自 ai_confirm 真实判断记录，没有记录时返回空数组，由前端展示空态。
     */
    public Map<String, Object> verdictMatrix() {
        List<Map<String, Object>> raw = recordMapper.countVerdictByModel();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int match = 0;
        int mismatch = 0;
        int unknown = 0;
        for (Map<String, Object> r : raw) {
            int m = toInt(r.get("matchCnt"));
            int mm = toInt(r.get("mismatchCnt"));
            int u = toInt(r.get("unknownCnt"));
            int total = m + mm + u;
            if (total == 0) {
                continue;
            }
            match += m;
            mismatch += mm;
            unknown += u;
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("model", String.valueOf(r.get("model")));
            item.put("match", m);
            item.put("mismatch", mm);
            item.put("unknown", u);
            item.put("total", total);
            // 该型号上“建议被采纳”的比例，便于横向比较哪个型号的资料命中更准
            item.put("rate", Math.round(m * 1000.0 / total) / 10.0);
            rows.add(item);
        }
        int total = match + mismatch + unknown;
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("rows", rows);
        result.put("match", match);
        result.put("mismatch", mismatch);
        result.put("unknown", unknown);
        result.put("total", total);
        result.put("rate", total == 0 ? 0 : Math.round(match * 1000.0 / total) / 10.0);
        return result;
    }

    /**
     * AI 建议闭环：报修 → 智能整理 → 手册命中 → 人工判定 → 关单沉淀 → 审核发布。
     * 每个节点都是真实计数，边上的数量等于下一节点的数量，用来说明“这条链现在跑到哪一步”。
     */
    public Map<String, Object> aiLoop() {
        int tickets = ticketMapper.countAll();
        int parsed = recordMapper.countParsed();
        int diagnosed = recordMapper.countDiagnosed();
        int confirms = recordMapper.countConfirm();
        int cases = recordMapper.countCaseFromTicket();
        int published = kbMapper.countCases();

        List<Map<String, Object>> nodes = new ArrayList<Map<String, Object>>();
        nodes.add(loopNode("客户报修", tickets, "提交上来的工单总数"));
        nodes.add(loopNode("智能整理", parsed, "标题抽成型号、报警码与现象"));
        nodes.add(loopNode("手册命中", diagnosed, "从手册召回证据并生成建议"));
        nodes.add(loopNode("人工判定", confirms, "工程师逐条判断建议是否成立"));
        nodes.add(loopNode("关单沉淀", cases, "关单时自动沉淀为案例"));
        nodes.add(loopNode("审核回流", published, "审核通过后重新进入检索"));

        List<Map<String, Object>> links = new ArrayList<Map<String, Object>>();
        links.add(loopLink("客户报修", "智能整理", parsed));
        links.add(loopLink("智能整理", "手册命中", diagnosed));
        links.add(loopLink("手册命中", "人工判定", confirms));
        links.add(loopLink("人工判定", "关单沉淀", cases));
        links.add(loopLink("关单沉淀", "审核回流", published));
        // 回流边：已发布案例重新成为下一次检索的证据，闭环在这里合上
        links.add(loopLink("审核回流", "手册命中", published));

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("nodes", nodes);
        result.put("links", links);
        result.put("matchCount", recordMapper.countMatch());
        return result;
    }

    private Map<String, Object> loopNode(String name, int value, String desc) {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        node.put("name", name);
        node.put("value", value);
        node.put("desc", desc);
        return node;
    }

    private Map<String, Object> loopLink(String source, String target, int value) {
        Map<String, Object> link = new LinkedHashMap<String, Object>();
        link.put("source", source);
        link.put("target", target);
        link.put("value", value);
        return link;
    }

    /**
     * 知识盲区：型号 × 报警码 上被判“不符合 / 无法判断”的条数。
     * 行列只取有判断记录的前 6 个，避免图过密；没有判断过的组合不出现。
     */
    public Map<String, Object> blindSpots() {
        List<Map<String, Object>> rows = recordMapper.listBlindSpots();
        Map<String, Integer> modelTotal = new LinkedHashMap<String, Integer>();
        Map<String, Integer> alarmBad = new LinkedHashMap<String, Integer>();
        int totalBad = 0;
        int totalJudge = 0;
        for (Map<String, Object> r : rows) {
            String model = String.valueOf(r.get("model"));
            String alarm = String.valueOf(r.get("alarm"));
            int bad = toInt(r.get("bad"));
            int total = toInt(r.get("total"));
            totalBad += bad;
            totalJudge += total;
            mergeCount(modelTotal, model, total);
            mergeCount(alarmBad, alarm, bad);
        }
        List<String> models = topKeys(modelTotal, 6);
        List<String> alarms = topKeys(alarmBad, 6);

        // 前 6 个型号与报警码固定顺序后，把每个组合的 bad / total 填进矩阵
        Map<String, int[]> grid = new HashMap<String, int[]>();
        for (Map<String, Object> r : rows) {
            String key = r.get("model") + "\u0001" + r.get("alarm");
            grid.put(key, new int[]{toInt(r.get("bad")), toInt(r.get("total"))});
        }
        List<List<Integer>> cells = new ArrayList<List<Integer>>();
        for (int x = 0; x < alarms.size(); x++) {
            for (int y = 0; y < models.size(); y++) {
                int[] v = grid.get(models.get(y) + "\u0001" + alarms.get(x));
                List<Integer> cell = new ArrayList<Integer>();
                cell.add(x);
                cell.add(y);
                cell.add(v == null ? 0 : v[0]);
                cell.add(v == null ? 0 : v[1]);
                cells.add(cell);
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("models", models);
        result.put("alarms", alarms);
        result.put("cells", cells);
        result.put("totalBad", totalBad);
        result.put("totalJudge", totalJudge);
        return result;
    }

    /**
     * 工单阶段耗时：等待受理（提交 → 接单）、诊断处理（接单 → 关单）、全流程（提交 → 关单）。
     * 只统计已关单且接单、关单时间齐全的工单；样本为 0 时前端展示占位说明。
     */
    public Map<String, Object> stageDuration() {
        List<Map<String, Object>> rows = ticketMapper.listStageDurations();
        List<Double> wait = new ArrayList<Double>();
        List<Double> handle = new ArrayList<Double>();
        List<Double> total = new ArrayList<Double>();
        for (Map<String, Object> row : rows) {
            wait.add(toMinutes(row.get("waitMin")));
            handle.add(toMinutes(row.get("handleMin")));
            total.add(toMinutes(row.get("totalMin")));
        }
        List<Map<String, Object>> stages = new ArrayList<Map<String, Object>>();
        stages.add(stageStat("wait", "等待受理", "提交到接单，派单同样写入接单时间", wait));
        stages.add(stageStat("handle", "诊断处理", "接单到关单，含现场排查与处理", handle));
        stages.add(stageStat("total", "全流程", "提交到关单的完整周期", total));

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("stages", stages);
        data.put("sample", wait.size());
        return data;
    }

    private Map<String, Object> stageStat(String key, String name, String desc, List<Double> values) {
        Map<String, Object> stat = new LinkedHashMap<String, Object>();
        stat.put("key", key);
        stat.put("name", name);
        stat.put("desc", desc);
        stat.put("median", values.isEmpty() ? 0.0 : round1(median(values)));
        stat.put("p90", values.isEmpty() ? 0.0 : round1(percentile(values, 0.9)));
        stat.put("avg", values.isEmpty() ? 0.0 : round1(average(values)));
        return stat;
    }

    /** 中位数：样本为偶数时取中间两个的平均 */
    private double median(List<Double> values) {
        List<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    /** P90：最近秩法，向上取整定位到真实样本，小样本不做插值 */
    private double percentile(List<Double> values, double ratio) {
        List<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        int rank = (int) Math.ceil(ratio * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }

    private double average(List<Double> values) {
        double sum = 0;
        for (Double v : values) {
            sum += v;
        }
        return sum / values.size();
    }

    /** 分钟数保留一位小数 */
    private double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    /** MySQL 除法结果可能以 BigDecimal 返回，统一转成分钟小数 */
    private double toMinutes(Object value) {
        if (value == null) {
            return 0;
        }
        try {
            return new java.math.BigDecimal(String.valueOf(value)).doubleValue();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void mergeCount(Map<String, Integer> map, String key, int add) {
        Integer old = map.get(key);
        map.put(key, old == null ? add : old + add);
    }

    /** 按计数倒序取前 n 个键，计数相同按名称排序保证图稳定 */
    private List<String> topKeys(Map<String, Integer> map, int n) {
        List<Map.Entry<String, Integer>> list = new ArrayList<Map.Entry<String, Integer>>(map.entrySet());
        list.sort(new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                int c = b.getValue() - a.getValue();
                return c != 0 ? c : a.getKey().compareTo(b.getKey());
            }
        });
        List<String> keys = new ArrayList<String>();
        for (int i = 0; i < list.size() && i < n; i++) {
            keys.add(list.get(i).getKey());
        }
        return keys;
    }

    /** MySQL 的 SUM 返回 BigDecimal，统一转成整数 */
    private int toInt(Object value) {
        if (value == null) {
            return 0;
        }
        try {
            return new java.math.BigDecimal(String.valueOf(value)).intValue();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 管理看板：在概览基础上增加型号分布、报警码排行、近 7 日趋势和知识沉淀量 */
    public Map<String, Object> dashboard() {
        Map<String, Object> map = overview();
        map.put("modelDist", ticketMapper.countByModel());
        map.put("alarmTop", ticketMapper.countByAlarm());
        map.put("daily", fillDaily(ticketMapper.dailyCount()));
        map.put("highRisk", ticketMapper.countHighRisk());
        map.put("caseCount", kbMapper.countCases());
        map.put("pendingCaseCount", kbMapper.countCaseByStatus("PENDING"));
        map.put("chunkCount", kbMapper.countChunks());
        map.put("sankey", buildSankey());
        return map;
    }

    /**
     * 故障归因流向：型号 → 报警码 → 根因分类。
     * 根因文本先归类再聚合，避免直接拿自由文本当节点导致图过密。
     */
    private Map<String, Object> buildSankey() {
        List<Map<String, Object>> rows = ticketMapper.listCauseFlow();
        Map<String, Integer> modelAlarm = new LinkedHashMap<String, Integer>();
        Map<String, Integer> alarmCause = new LinkedHashMap<String, Integer>();
        Set<String> models = new LinkedHashSet<String>();
        Set<String> alarms = new LinkedHashSet<String>();
        Set<String> causes = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String model = String.valueOf(row.get("model"));
            String alarm = String.valueOf(row.get("alarm"));
            String cause = causeCategory(String.valueOf(row.get("cause")));
            models.add(model);
            alarms.add(alarm);
            causes.add(cause);
            merge(modelAlarm, model + "\u0001" + alarm);
            merge(alarmCause, alarm + "\u0001" + cause);
        }
        List<Map<String, Object>> nodes = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> links = new ArrayList<Map<String, Object>>();
        for (String m : models) {
            nodes.add(sankeyNode(m, 0));
        }
        for (String a : alarms) {
            nodes.add(sankeyNode(a, 1));
        }
        for (String c : causes) {
            nodes.add(sankeyNode(c, 2));
        }
        for (Map.Entry<String, Integer> e : modelAlarm.entrySet()) {
            links.add(sankeyLink(e.getKey(), e.getValue()));
        }
        for (Map.Entry<String, Integer> e : alarmCause.entrySet()) {
            links.add(sankeyLink(e.getKey(), e.getValue()));
        }
        Map<String, Object> sankey = new LinkedHashMap<String, Object>();
        sankey.put("nodes", nodes);
        sankey.put("links", links);
        return sankey;
    }

    private void merge(Map<String, Integer> map, String key) {
        Integer old = map.get(key);
        map.put(key, old == null ? 1 : old + 1);
    }

    private Map<String, Object> sankeyNode(String name, int depth) {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        node.put("name", name);
        node.put("depth", depth);
        return node;
    }

    private Map<String, Object> sankeyLink(String key, int value) {
        String[] parts = key.split("\u0001");
        Map<String, Object> link = new LinkedHashMap<String, Object>();
        link.put("source", parts[0]);
        link.put("target", parts[1]);
        link.put("value", value);
        return link;
    }

    /** 把自由文本根因归入五类可读分类，便于流向图聚合 */
    private String causeCategory(String cause) {
        if (cause == null || cause.trim().isEmpty()) {
            return "根因未归类";
        }
        if (cause.contains("传感器") || cause.contains("光电") || cause.contains("色标")
                || cause.contains("检测") || cause.contains("开关") || cause.contains("接近")) {
            return "根因·传感器与检测";
        }
        if (cause.contains("加热") || cause.contains("温") || cause.contains("热电偶") || cause.contains("制冷")) {
            return "根因·温控与加热";
        }
        if (cause.contains("膜") || cause.contains("耗材") || cause.contains("胶") || cause.contains("带料")) {
            return "根因·膜材与耗材";
        }
        if (cause.contains("刀") || cause.contains("轴承") || cause.contains("皮带")
                || cause.contains("齿轮") || cause.contains("电机") || cause.contains("传动")
                || cause.contains("气缸") || cause.contains("气路") || cause.contains("滑轨")) {
            return "根因·机械与传动";
        }
        if (cause.contains("参数") || cause.contains("设置") || cause.contains("程序")
                || cause.contains("标定") || cause.contains("校准") || cause.contains("复位")) {
            return "根因·参数与设置";
        }
        return "根因·其他";
    }

    /** 把查询结果补齐为连续 7 天，避免图表出现断档 */
    private List<Map<String, Object>> fillDaily(List<Map<String, Object>> rows) {
        Map<String, Long> counts = new HashMap<String, Long>();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                Object day = row.get("day");
                Object cnt = row.get("cnt");
                if (day != null) {
                    counts.put(String.valueOf(day), cnt == null ? 0L : Long.parseLong(String.valueOf(cnt)));
                }
            }
        }
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        java.time.LocalDate today = java.time.LocalDate.now();
        for (int i = 6; i >= 0; i--) {
            String day = today.minusDays(i).toString();
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("day", day);
            item.put("cnt", counts.getOrDefault(day, 0L));
            list.add(item);
        }
        return list;
    }

    /** 工单号：WO + 毫秒时间戳 + 两位序号，同一毫秒内连续建单也不会撞唯一键 */
    private String buildTicketNo() {
        String ts = new SimpleDateFormat("yyyyMMddHHmmssSSS").format(new Date());
        int seq = NO_SEQ.incrementAndGet() % 100;
        return "WO" + ts + String.format("%02d", seq);
    }

    private String buildSymptom(Ticket ticket) {
        StringBuilder sb = new StringBuilder();
        if (ticket.getDeviceModel() != null) {
            sb.append(ticket.getDeviceModel()).append(" ");
        }
        if (ticket.getAlarmCode() != null) {
            sb.append("报警 ").append(ticket.getAlarmCode()).append(" ");
        }
        String desc = ticket.getRawDesc() == null ? "" : ticket.getRawDesc();
        sb.append(desc.length() > 40 ? desc.substring(0, 40) : desc);
        return sb.toString();
    }

    private String emptyToNull(String s) {
        return (s == null || s.trim().isEmpty()) ? null : s.trim();
    }
}
