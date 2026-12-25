package ticket.insight.workorder.entity;

public class KbChunk {
    private Long id;
    private String docTitle;
    private String deviceModel;
    private Integer pageNo;
    private String content;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDocTitle() { return docTitle; }
    public void setDocTitle(String docTitle) { this.docTitle = docTitle; }
    public String getDeviceModel() { return deviceModel; }
    public void setDeviceModel(String deviceModel) { this.deviceModel = deviceModel; }
    public Integer getPageNo() { return pageNo; }
    public void setPageNo(Integer pageNo) { this.pageNo = pageNo; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
