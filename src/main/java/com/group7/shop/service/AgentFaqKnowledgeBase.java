package com.group7.shop.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 本地 FAQ 知识库（迭代 6 阶段 4，邱圣洁）。
 * 覆盖定制/售后/规格三类深度咨询；命中即直接返回，LLM 未配置或异常时亦作兜底。
 * 规则可扩展：新增关键词与对应话术即可。
 */
@Component
public class AgentFaqKnowledgeBase {

    private final List<FaqEntry> entries = List.of(
            new FaqEntry(List.of("定制", "定做", "刻字", "印字", "印logo", "印刷", "图案", "个性化"),
                    "本店支持商品定制：可提供刻字、印 logo 或定制图案等服务。定制需求请在下单时备注，或先联系卖家确认工期与费用；定制商品一般不支持无理由退换，请确认需求后再下单。"),
            new FaqEntry(List.of("退货", "退款", "换货", "售后", "保修", "坏了", "质量问题", "退换"),
                    "售后政策：商品签收后 7 天内支持无理由退货（不影响二次销售），质量问题 15 天内可换货或保修。请在订单详情页发起售后申请并上传凭证，我们会尽快处理。"),
            new FaqEntry(List.of("尺寸", "规格", "尺码", "大小", "颜色", "材质", "参数", "长宽", "重量", "容量"),
                    "商品的规格参数（尺寸、材质、容量等）请以商品详情页标注为准；如页面未列您关注的参数，可直接告诉我们具体想了解哪一项，我为您查询或转接卖家确认。")
    );

    /** 命中任一关键词即返回对应话术；未命中返回 empty。 */
    public Optional<String> match(String question) {
        if (question == null || question.isBlank()) {
            return Optional.empty();
        }
        String q = question.toLowerCase();
        for (FaqEntry entry : entries) {
            if (entry.keywords().stream().anyMatch(q::contains)) {
                return Optional.of(entry.answer());
            }
        }
        return Optional.empty();
    }

    private record FaqEntry(List<String> keywords, String answer) {
    }
}
