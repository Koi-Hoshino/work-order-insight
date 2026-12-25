package ticket.insight.workorder.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 相似工单打分用的 Dice 系数。纯计算，不依赖数据库。
 */
class TicketServiceSimilarTest {

    private final TicketService ticketService = new TicketService();

    @Test
    @DisplayName("同类症状的相似度明显高于无关描述")
    void similarHigherThanUnrelated() {
        double same = ticketService.bigramDice("封口不牢，一撕就开", "封口不牢易撕开");
        double diff = ticketService.bigramDice("封口不牢，一撕就开", "显示屏黑屏无法开机");
        assertTrue(same > 0.3, "同类症状应高于 0.3，实际 " + same);
        assertTrue(diff < 0.1, "无关描述应低于 0.1，实际 " + diff);
    }

    @Test
    @DisplayName("空文本与纯标点的相似度为 0")
    void zeroForEmptyText() {
        assertEquals(0.0, ticketService.bigramDice(null, "封口不牢"));
        assertEquals(0.0, ticketService.bigramDice("", "封口不牢"));
        assertEquals(0.0, ticketService.bigramDice("，。！", "封口不牢"));
    }
}
