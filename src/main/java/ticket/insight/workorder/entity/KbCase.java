package ticket.insight.workorder.entity;

import java.util.Date;
import java.util.List;

public class KbCase {
    private Long id;
    private String deviceModel;
    private String symptom;
    private String cause;
    private String solution;
    private Long sourceTicketId;
    private Date createTime;
    private String status;
    private Long reviewedBy;
    private Date reviewedAt;
    private String reviewNote;
    private String reviewerName;
    private String sourceTicketNo;
    private List<KbCaseReviewLog> reviewLogs;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDeviceModel() { return deviceModel; }
    public void setDeviceModel(String deviceModel) { this.deviceModel = deviceModel; }
    public String getSymptom() { return symptom; }
    public void setSymptom(String symptom) { this.symptom = symptom; }
    public String getCause() { return cause; }
    public void setCause(String cause) { this.cause = cause; }
    public String getSolution() { return solution; }
    public void setSolution(String solution) { this.solution = solution; }
    public Long getSourceTicketId() { return sourceTicketId; }
    public void setSourceTicketId(Long sourceTicketId) { this.sourceTicketId = sourceTicketId; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public Date getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Date reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
    public String getReviewerName() { return reviewerName; }
    public void setReviewerName(String reviewerName) { this.reviewerName = reviewerName; }
    public String getSourceTicketNo() { return sourceTicketNo; }
    public void setSourceTicketNo(String sourceTicketNo) { this.sourceTicketNo = sourceTicketNo; }
    public List<KbCaseReviewLog> getReviewLogs() { return reviewLogs; }
    public void setReviewLogs(List<KbCaseReviewLog> reviewLogs) { this.reviewLogs = reviewLogs; }
}
