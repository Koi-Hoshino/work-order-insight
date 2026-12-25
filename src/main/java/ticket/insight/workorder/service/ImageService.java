package ticket.insight.workorder.service;

import ticket.insight.workorder.common.BusinessException;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.entity.TicketImage;
import ticket.insight.workorder.mapper.TicketImageMapper;
import ticket.insight.workorder.mapper.TicketMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 现场照片上传与查询。
 * 只接受图片类型并限制大小，落盘文件名用随机串，避免原始文件名带来的路径穿越问题。
 */
@Service
public class ImageService {

    private static final List<String> ALLOWED_EXT = Arrays.asList("jpg", "jpeg", "png", "webp");
    private static final long MAX_SIZE = 5L * 1024 * 1024;

    @Autowired
    private TicketImageMapper ticketImageMapper;
    @Autowired
    private TicketMapper ticketMapper;

    @Value("${workorder.upload-dir:uploads}")
    private String uploadDir;

    public List<TicketImage> upload(Long ticketId, MultipartFile file, Long uploaderId) {
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException(400, "图片不能超过 5MB");
        }
        String original = file.getOriginalFilename() == null ? "photo" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot < 0 ? "" : original.substring(dot + 1).toLowerCase();
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BusinessException(400, "只支持 jpg / png / webp 格式的图片");
        }
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            file.transferTo(dir.resolve(fileName).toFile());
        } catch (IOException e) {
            System.err.println("图片保存失败：" + e);
            throw new BusinessException(500, "图片保存失败，请稍后重试");
        }

        TicketImage image = new TicketImage();
        image.setTicketId(ticketId);
        image.setFileName(fileName);
        image.setOriginalName(original.length() > 150 ? original.substring(0, 150) : original);
        image.setSizeKb((int) Math.max(1, file.getSize() / 1024));
        image.setUploaderId(uploaderId);
        ticketImageMapper.insert(image);
        return ticketImageMapper.listByTicket(ticketId);
    }

    public List<TicketImage> list(Long ticketId) {
        return ticketImageMapper.listByTicket(ticketId);
    }

    /**
     * 删除现场照片：工程师可以删本单任意照片，客户只能删自己上传的那张。
     * 演示图（demo/ 开头）不是上传文件，不做磁盘删除。
     */
    public List<TicketImage> delete(Long ticketId, Long imageId, Long userId, String role) {
        TicketImage image = ticketImageMapper.getById(imageId);
        if (image == null || !ticketId.equals(image.getTicketId())) {
            throw new BusinessException(404, "照片不存在或不属于该工单");
        }
        boolean engineer = "ENGINEER".equals(role);
        boolean ownUpload = image.getUploaderId() != null && image.getUploaderId().equals(userId);
        if (!engineer && !ownUpload) {
            throw new BusinessException(403, "只能删除自己上传的照片");
        }
        ticketImageMapper.delete(imageId);
        String fileName = image.getFileName();
        if (fileName != null && !fileName.startsWith("demo/")) {
            try {
                Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
                Path target = dir.resolve(fileName).normalize();
                // 只删上传目录内的文件，避免通过文件名跳出目录
                if (target.startsWith(dir)) {
                    Files.deleteIfExists(target);
                }
            } catch (IOException e) {
                // 磁盘文件删不掉不影响记录删除，留个日志即可
                System.err.println("删除照片文件失败：" + e.getMessage());
            }
        }
        return ticketImageMapper.listByTicket(ticketId);
    }
}
