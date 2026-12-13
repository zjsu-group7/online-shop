package com.group7.shop.dto;

import java.util.List;

/**
 * 商家智能体 chat 响应（迭代 6 阶段 4，邱圣洁）。
 * 对齐分工契约：{ answer, products }，agent 接口直接返回协议对象，不包 Web 的 {code,message,data}。
 *
 * @param answer   回复文本
 * @param products 关联商品 id 列表（格式 P-{id}），纯咨询返回空列表
 */
public record AgentChatResponse(String answer, List<String> products) {
}
