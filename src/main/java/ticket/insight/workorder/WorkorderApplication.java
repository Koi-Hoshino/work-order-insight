package ticket.insight.workorder;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("ticket.insight.workorder.mapper")
public class WorkorderApplication {
    public static void main(String[] args) {
        SpringApplication.run(WorkorderApplication.class, args);
    }
}
