package ticket.insight.workorder.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ticket.insight.workorder.ai.PromptTemplates;
import ticket.insight.workorder.ai.SparkClient;
import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.KbChunk;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.mapper.KbMapper;
import ticket.insight.workorder.mapper.RecordMapper;
import ticket.insight.workorder.mapper.TicketMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * AI 编排层：负责组装提示词、调用模型、校验输出、回写业务数据。
 * 模型不可用时一律降级，不阻断工单流转。
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    /** 领域关键词，用于知识库片段打分召回（教学版替代向量检索） */
    private static final String[] KEYWORDS = {
            "膜", "色标", "传感器", "封切", "温度", "温控", "热电偶", "跑偏",
            "张力", "报警", "异响", "漏油", "皮带", "切刀", "导向", "积料", "封口"
    };

    /** 高风险规则词：命中即强制升级，模型无权降低等级 */
    private static final String[] RISK_WORDS = {
            "漏电", "冒烟", "冒火", "焦糊", "触电", "起火", "安全门", "防护门", "高温裸露", "人员受伤"
    };

    /** 否定词：命中词前面出现这些词，说明客户是在排除该风险，不升级等级 */
    private static final String[] NEGATIONS = {
            "没有", "没闻到", "没见", "未见", "无", "未", "不含", "不存在", "排除"
    };

    @Autowired
    private TicketMapper ticketMapper;
    @Autowired
    private KbMapper kbMapper;
    @Autowired
    private RecordMapper recordMapper;
    @Autowired
    private SparkClient sparkClient;
    @Autowired
    private ObjectMapper objectMapper;

    // ========================= 一、结构化抽取 =========================

    public Map<String, Object> parse(Long ticketId) {
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new RuntimeException("工单不存在");
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("rawDesc", ticket.getRawDesc());

        if (!sparkClient.isEnabled()) {
            return degrade(result, "未配置模型密钥，智能整理暂不可用，工单可正常提交与流转");
        }

        long start = System.currentTimeMillis();
        String content;
        try {
            content = sparkClient.chat(PromptTemplates.PARSE_SYSTEM,
                    PromptTemplates.parseUser(ticket.getRawDesc(),
                            ticket.getDeviceModel(), ticket.getAlarmCode()));
        } catch (Exception e) {
            log.warn("结构化抽取调用失败：{}", e.getMessage());
            return degrade(result, "智能整理暂不可用，工单可正常提交与流转");
        }
        int cost = (int) (System.currentTimeMillis() - start);

        JsonNode node = readJson(content);
        String deviceModel = node.path("deviceModel").asText("");
        String alarmCode = node.path("alarmCode").asText("");
        String symptom = node.path("symptom").asText("");
        String trigger = node.path("trigger").asText("");
        String frequency = node.path("frequency").asText("");
        String riskLevel = "HIGH".equalsIgnoreCase(node.path("riskLevel").asText()) ? "HIGH" : "LOW";
        String riskReason = node.path("riskReason").asText("");

        // 规则优先：模型可以升级风险，不能降级
        String hitWord = matchRiskWord(ticket.getRawDesc());
        if (hitWord != null) {
            riskLevel = "HIGH";
            riskReason = "规则命中高风险关键词：" + hitWord;
        }

        ticketMapper.updateParse(ticketId, emptyToNull(deviceModel), emptyToNull(alarmCode),
                content, riskLevel, riskReason);
        recordMapper.insertAiLog(ticketId, "PARSE", sparkClient.getModel(),
                ticket.getRawDesc(), content, cost);

        result.put("aiAvailable", true);
        result.put("deviceModel", deviceModel);
        result.put("alarmCode", alarmCode);
        result.put("symptom", symptom);
        result.put("trigger", trigger);
        result.put("frequency", frequency);
        result.put("riskLevel", riskLevel);
        result.put("riskReason", riskReason);
        result.put("missing", toList(node.path("missing")));
        // 提示词要求最多 2 条追问，模型偶尔会给 3 到 4 条，这里做兜底截断，保证产品行为一致
        result.put("questions", limit(toList(node.path("questions")), 2));
        return result;
    }

    // ========================= 二、辅助诊断 =========================

    public Map<String, Object> diagnose(Long ticketId) {
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new RuntimeException("工单不存在");
        }
        String model = emptyToNull(ticket.getDeviceModel());

        // 1. 按型号过滤 + 关键词打分召回手册片段，取前 5
        List<KbChunk> chunks = rankChunks(kbMapper.listChunk(model),
                nullToEmpty(ticket.getRawDesc()) + " " + nullToEmpty(ticket.getAlarmCode()), 5);

        // 2. 同型号历史案例，取前 3
        List<KbCase> caseList = kbMapper.listCase(model);
        if (caseList.size() > 3) {
            caseList = caseList.subList(0, 3);
        }

        // 3. 组装证据与编号，编号与前端引用一一对应
        StringBuilder evidenceText = new StringBuilder();
        List<Map<String, Object>> evidence = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk c = chunks.get(i);
            int no = i + 1;
            evidenceText.append("[").append(no).append("] 来源：").append(c.getDocTitle());
            if (c.getPageNo() != null) {
                evidenceText.append(" 第").append(c.getPageNo()).append("页");
            }
            evidenceText.append("\n").append(c.getContent()).append("\n\n");

            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("no", no);
            item.put("id", c.getId());
            item.put("docTitle", c.getDocTitle());
            item.put("pageNo", c.getPageNo());
            item.put("content", c.getContent());
            evidence.add(item);
        }

        StringBuilder caseText = new StringBuilder();
        for (KbCase c : caseList) {
            caseText.append("- 型号 ").append(c.getDeviceModel())
                    .append("｜症状：").append(c.getSymptom())
                    .append("｜根因：").append(c.getCause())
                    .append("｜措施：").append(c.getSolution()).append("\n");
        }
        if (caseList.isEmpty()) {
            caseText.append("无相似历史案例。\n");
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("evidence", evidence);
        result.put("cases", caseList);

        // 安全门禁：高风险工单在工程师核实前不生成常规排查建议
        if (isRiskBlocked(ticket)) {
            result.put("aiAvailable", false);
            result.put("blocked", true);
            result.put("causes", new ArrayList<Object>());
            result.put("evidence", new ArrayList<Object>());
            result.put("cases", new ArrayList<Object>());
            result.put("note", "该工单已判定为高风险，暂停生成常规排查建议。请先按安全规程停机断电、隔离危险区域，并由工程师核实风险后再获取建议。");
            return result;
        }

        if (evidence.isEmpty()) {
            result.put("aiAvailable", false);
            result.put("causes", new ArrayList<Object>());
            result.put("note", "知识库中没有匹配到该型号的资料，建议转专家处理");
            return result;
        }
        if (!sparkClient.isEnabled()) {
            result.put("aiAvailable", false);
            result.put("causes", new ArrayList<Object>());
            result.put("note", "智能建议暂不可用，以上为精确检索结果，请人工判断");
            return result;
        }

        long start = System.currentTimeMillis();
        String content;
        try {
            content = sparkClient.chat(PromptTemplates.DIAGNOSE_SYSTEM,
                    PromptTemplates.diagnoseUser(ticket.getDeviceModel(), ticket.getAlarmCode(),
                            ticket.getRawDesc(), evidenceText.toString(), caseText.toString()));
        } catch (Exception e) {
            log.warn("诊断调用失败：{}", e.getMessage());
            result.put("aiAvailable", false);
            result.put("causes", new ArrayList<Object>());
            result.put("note", "智能建议暂不可用，以上为精确检索结果，请人工判断");
            return result;
        }
        int cost = (int) (System.currentTimeMillis() - start);

        JsonNode node = readJson(content);
        List<Map<String, Object>> causes = parseCauses(node.path("causes"), evidence.size());
        recordMapper.insertAiLog(ticketId, "DIAGNOSE", sparkClient.getModel(),
                evidenceText.toString(), content, cost);

        String note = node.path("note").asText("");
        if (causes.isEmpty() && note.trim().isEmpty()) {
            note = "模型未给出带有效证据的候选原因，请结合检索资料人工判断";
        }
        String generatedAt = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        result.put("aiAvailable", true);
        result.put("causes", causes);
        result.put("note", note);
        result.put("generatedAt", generatedAt);
        persistDiagnosis(ticketId, generatedAt, causes, evidence, caseList, note);
        return result;
    }

    /** 把本次诊断的建议、引用证据和生成时间写入工单，刷新详情后可继续查看 */
    private void persistDiagnosis(Long ticketId, String generatedAt, List<Map<String, Object>> causes,
                                  List<Map<String, Object>> evidence, List<KbCase> cases, String note) {
        try {
            Map<String, Object> saved = new LinkedHashMap<String, Object>();
            saved.put("aiAvailable", true);
            saved.put("generatedAt", generatedAt);
            saved.put("model", sparkClient.getModel());
            saved.put("causes", causes);
            saved.put("evidence", evidence);
            saved.put("cases", cases);
            saved.put("note", note);
            ticketMapper.updateDiagnosis(ticketId, objectMapper.writeValueAsString(saved));
        } catch (Exception e) {
            // 持久化失败不影响本次返回，AI 调用日志仍然保留原始结果
            log.warn("诊断结果持久化失败：{}", e.getMessage());
        }
    }

    /** 高风险且工程师尚未核实时，拦截常规诊断 */
    boolean isRiskBlocked(Ticket ticket) {
        return "HIGH".equals(ticket.getRiskLevel())
                && (ticket.getRiskVerified() == null || ticket.getRiskVerified() == 0);
    }

    /**
     * 解析模型返回的候选原因，并做证据校验：
     * 只保留引用了有效证据编号（1..evidenceCount）的原因，每条最多 3 个引用，最多返回 3 条原因。
     */
    List<Map<String, Object>> parseCauses(JsonNode causeNodes, int evidenceCount) {
        List<Map<String, Object>> causes = new ArrayList<Map<String, Object>>();
        if (causeNodes == null || !causeNodes.isArray()) {
            return causes;
        }
        for (JsonNode cn : causeNodes) {
            String cause = cn.path("cause").asText("").trim();
            if (cause.isEmpty()) {
                continue;
            }
            List<Integer> evidenceNos = new ArrayList<Integer>();
            for (JsonNode n : cn.path("evidence")) {
                if (!n.isIntegralNumber()) {
                    continue;
                }
                int no = n.asInt();
                if (no >= 1 && no <= evidenceCount && !evidenceNos.contains(no)) {
                    evidenceNos.add(no);
                }
            }
            if (evidenceNos.isEmpty()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("cause", cause);
            item.put("steps", cn.path("steps").asText("").trim());
            String confidence = cn.path("confidence").asText("中");
            item.put("confidence", confidence.trim().isEmpty() ? "中" : confidence.trim());
            item.put("evidence", evidenceNos);
            causes.add(item);
            if (causes.size() >= 3) {
                break;
            }
        }
        return causes;
    }

    // ========================= 三、右下角小助手问答 =========================

    /**
     * 知识库问答：按问题召回手册片段 → 让模型只依据片段作答 → 回传引用编号。
     * 未命中片段或模型不可用时都如实说明，不生成没有依据的答案。
     */
    public Map<String, Object> chat(String question) {
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) {
            throw new RuntimeException("请输入想咨询的问题");
        }
        if (q.length() > 200) {
            q = q.substring(0, 200);
        }
        List<KbChunk> chunks = recall(q, 4);
        List<Map<String, Object>> refs = new ArrayList<Map<String, Object>>();
        StringBuilder evidenceText = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk c = chunks.get(i);
            int no = i + 1;
            evidenceText.append("[").append(no).append("] 来源：").append(c.getDocTitle());
            if (c.getPageNo() != null) {
                evidenceText.append(" 第").append(c.getPageNo()).append("页");
            }
            evidenceText.append("\n").append(c.getContent()).append("\n\n");

            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("no", no);
            item.put("id", c.getId());
            item.put("docTitle", c.getDocTitle());
            item.put("pageNo", c.getPageNo());
            item.put("deviceModel", c.getDeviceModel());
            item.put("content", c.getContent());
            refs.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("question", q);
        result.put("refs", refs);
        result.put("aiAvailable", false);
        // mode：kb＝有手册依据，general＝未命中手册走通用经验，none＝模型不可用且没有片段
        result.put("mode", "none");

        if (!sparkClient.isEnabled()) {
            result.put("answer", refs.isEmpty()
                    ? "当前没有配置模型密钥，小助手无法回答。可以到知识库页按型号检索手册片段。"
                    : "当前没有配置模型密钥，小助手无法生成回答。下面是从知识库精确检索到的资料片段，可以直接点开查看。");
            result.put("note", "模型不可用");
            return result;
        }

        // 手册没命中时退到通用问答，但会明确标注“没有引用手册”，不假装有依据
        boolean general = refs.isEmpty();
        long start = System.currentTimeMillis();
        String content;
        try {
            content = general
                    ? sparkClient.chat(PromptTemplates.CHAT_GENERAL_SYSTEM,
                    PromptTemplates.chatGeneralUser(q))
                    : sparkClient.chat(PromptTemplates.CHAT_SYSTEM,
                    PromptTemplates.chatUser(q, evidenceText.toString()));
        } catch (Exception e) {
            log.warn("小助手问答调用失败：{}", e.getMessage());
            result.put("answer", general
                    ? "模型暂时不可用，稍后再试；也可以到知识库页按型号检索手册片段。"
                    : "模型暂时不可用，先看下面检索到的资料片段。");
            result.put("note", "模型调用失败");
            return result;
        }
        log.info("小助手问答完成，模式 {}，耗时 {} ms", general ? "general" : "kb",
                System.currentTimeMillis() - start);

        String answer = content == null ? "" : content.trim();
        if (answer.isEmpty()) {
            result.put("answer", general
                    ? "模型没有返回内容，换个说法再问一次。"
                    : "模型没有返回内容，请查看下面检索到的资料片段。");
            return result;
        }
        result.put("aiAvailable", true);
        result.put("mode", general ? "general" : "kb");
        if (general) {
            result.put("note", "知识库未命中，以下为通用经验，未引用手册");
        }
        result.put("answer", answer);
        return result;
    }

    /** 只保留真正命中领域关键词的片段，避免答非所问还硬凑引用 */
    private List<KbChunk> recall(String query, int topN) {
        List<KbChunk> all = kbMapper.listChunk(null);
        final Map<KbChunk, Integer> score = new HashMap<KbChunk, Integer>();
        List<KbChunk> hits = new ArrayList<KbChunk>();
        for (KbChunk c : all) {
            if (c.getContent() == null) {
                continue;
            }
            int s = 0;
            for (String k : KEYWORDS) {
                if (query.contains(k) && c.getContent().contains(k)) {
                    s += 2;
                }
            }
            if (s > 0) {
                score.put(c, s);
                hits.add(c);
            }
        }
        Collections.sort(hits, new Comparator<KbChunk>() {
            public int compare(KbChunk a, KbChunk b) {
                return score.get(b) - score.get(a);
            }
        });
        return hits.size() > topN ? new ArrayList<KbChunk>(hits.subList(0, topN)) : hits;
    }

    // ========================= 工具方法 =========================

    /** 关键词命中打分，命中越多排越前；没有命中的片段也保留，避免召回为空 */
    private List<KbChunk> rankChunks(List<KbChunk> all, String query, int topN) {
        final Map<KbChunk, Integer> score = new HashMap<KbChunk, Integer>();
        for (KbChunk c : all) {
            int s = 0;
            for (String k : KEYWORDS) {
                if (query.contains(k) && c.getContent().contains(k)) {
                    s += 2;
                }
                if (c.getContent().contains(k)) {
                    s += 1;
                }
            }
            score.put(c, s);
        }
        Collections.sort(all, new Comparator<KbChunk>() {
            public int compare(KbChunk a, KbChunk b) {
                return score.get(b) - score.get(a);
            }
        });
        return all.size() > topN ? all.subList(0, topN) : all;
    }

    /**
     * 命中高风险关键词才返回。
     * 同一关键词可能在文中出现多次，逐个位置判断：前 6 个字里出现否定词就跳过，
     * 避免「没有闻到焦糊味」这类排除性描述被误判为高风险。
     */
    String matchRiskWord(String text) {
        if (text == null) {
            return null;
        }
        for (String w : RISK_WORDS) {
            int from = 0;
            while (true) {
                int i = text.indexOf(w, from);
                if (i < 0) {
                    break;
                }
                String prefix = text.substring(Math.max(0, i - 6), i);
                if (!isNegated(prefix)) {
                    return w;
                }
                from = i + w.length();
            }
        }
        return null;
    }

    boolean isNegated(String prefix) {
        for (String n : NEGATIONS) {
            if (prefix.contains(n)) {
                return true;
            }
        }
        return false;
    }

    /** 模型可能返回 ```json 包裹，这里做容错截取 */
    private JsonNode readJson(String content) {
        if (content == null) {
            return objectMapper.createObjectNode();
        }
        String s = content.trim();
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(s.substring(a, b + 1));
        } catch (Exception e) {
            log.warn("模型输出非合法 JSON：{}", s);
            return objectMapper.createObjectNode();
        }
    }

    private List<String> toList(JsonNode node) {
        List<String> list = new ArrayList<String>();
        if (node != null && node.isArray()) {
            for (JsonNode n : node) {
                String v = n.asText("");
                if (!v.isEmpty()) {
                    list.add(v);
                }
            }
        }
        return list;
    }

    /** 截断列表，用于约束模型输出的条数 */
    private List<String> limit(List<String> list, int max) {
        if (list.size() <= max) {
            return list;
        }
        return new ArrayList<String>(list.subList(0, max));
    }

    private Map<String, Object> degrade(Map<String, Object> result, String msg) {
        result.put("aiAvailable", false);
        result.put("message", msg);
        result.put("missing", new ArrayList<String>());
        result.put("questions", new ArrayList<String>());
        return result;
    }

    private String emptyToNull(String s) {
        return (s == null || s.trim().isEmpty()) ? null : s.trim();
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
