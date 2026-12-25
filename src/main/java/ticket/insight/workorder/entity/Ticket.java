package ticket.insight.workorder.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Date;

public class Ticket {
    private Long id;
    private String ticketNo;
    private Long customerId;
    private Long engineerId;
    private String deviceModel;
    private String alarmCode;
    private String rawDesc;      // 客户原始描述，永不改写
    private String aiSummary;     // AI 结构化 JSON
    private String diagnosisJson; // 最近一次 AI 辅助诊断结果 JSON，仅工程师详情解析返回
    private String riskLevel;     // LOW / HIGH
    private String riskReason;
    // 人工复核：1 表示工程师已确认当前无安全风险，警示收起；重新整理后自动重置
    private Integer riskVerified;
    private String riskVerifyNote;
    private String status;        // PENDING / PROCESSING / CLOSED
    private String rootCause;
    private String solution;
    private Date createTime;
    private Date claimTime;
    private Date closeTime;

    // 连表查询带出的展示字段，不对应数据库列
    private String customerName;
    private String engineerName;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTicketNo() { return ticketNo; }
    public void setTicketNo(String ticketNo) { this.ticketNo = ticketNo; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public Long getEngineerId() { return engineerId; }
    public void setEngineerId(Long engineerId) { this.engineerId = engineerId; }
    public String getDeviceModel() { return deviceModel; }
    public void setDeviceModel(String deviceModel) { this.deviceModel = deviceModel; }
    public String getAlarmCode() { return alarmCode; }
    public void setAlarmCode(String alarmCode) { this.alarmCode = alarmCode; }
    public String getRawDesc() { return rawDesc; }
    public void setRawDesc(String rawDesc) { this.rawDesc = rawDesc; }
    public String getAiSummary() { return aiSummary; }
    public void setAiSummary(String aiSummary) { this.aiSummary = aiSummary; }
    @JsonIgnore
    public String getDiagnosisJson() { return diagnosisJson; }
    public void setDiagnosisJson(String diagnosisJson) { this.diagnosisJson = diagnosisJson; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
    public String getRiskReason() { return riskReason; }
    public void setRiskReason(String riskReason) { this.riskReason = riskReason; }
    public Integer getRiskVerified() { return riskVerified; }
    public void setRiskVerified(Integer riskVerified) { this.riskVerified = riskVerified; }
    public String getRiskVerifyNote() { return riskVerifyNote; }
    public void setRiskVerifyNote(String riskVerifyNote) { this.riskVerifyNote = riskVerifyNote; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRootCause() { return rootCause; }
    public void setRootCause(String rootCause) { this.rootCause = rootCause; }
    public String getSolution() { return solution; }
    public void setSolution(String solution) { this.solution = solution; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Date getClaimTime() { return claimTime; }
    public void setClaimTime(Date claimTime) { this.claimTime = claimTime; }
    public Date getCloseTime() { return closeTime; }
    public void setCloseTime(Date closeTime) { this.closeTime = closeTime; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getEngineerName() { return engineerName; }
    public void setEngineerName(String engineerName) { this.engineerName = engineerName; }
}
