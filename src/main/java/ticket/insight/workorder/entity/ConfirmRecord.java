package ticket.insight.workorder.entity;

import java.util.Date;

/** 工程师对 AI 候选原因的判断记录：MATCH / MISMATCH / UNKNOWN */
public class ConfirmRecord {
    private Long id;
    private Long ticketId;
    private String causeText;
    private String verdict;
    private Long engineerId;
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTicketId() { return ticketId; }
    public void setTicketId(Long ticketId) { this.ticketId = ticketId; }
    public String getCauseText() { return causeText; }
    public void setCauseText(String causeText) { this.causeText = causeText; }
    public String getVerdict() { return verdict; }
    public void setVerdict(String verdict) { this.verdict = verdict; }
    public Long getEngineerId() { return engineerId; }
    public void setEngineerId(Long engineerId) { this.engineerId = engineerId; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
