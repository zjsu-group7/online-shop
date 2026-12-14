package com.group7.shop.service;

import com.group7.shop.common.PasswordHasher;
import com.group7.shop.entity.Customer;
import com.group7.shop.repository.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 预置「智能体买家」账号（李婉婷负责，Agent+ 升级）。
 */
@Component
public class AgentBuyerInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AgentBuyerInitializer.class);
    public static final String AGENT_BUYER_USERNAME = "agent-buyer";
    private static final String AGENT_BUYER_PHONE = "00000000000";

    private final CustomerRepository customerRepository;

    public AgentBuyerInitializer(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Override
    public void run(String... args) {
        if (customerRepository.existsByUsernameIgnoreCase(AGENT_BUYER_USERNAME)) {
            return;
        }
        String salt = PasswordHasher.generateSalt();
        String password = UUID.randomUUID().toString();
        Customer agentBuyer = new Customer(
                AGENT_BUYER_USERNAME,
                salt,
                salt + ":" + PasswordHasher.hash(salt, password),
                AGENT_BUYER_PHONE,
                null);
        customerRepository.save(agentBuyer);
        log.info("已预置智能体买家账号 [{}]（Agent+ 升级），智能体下单将挂此账号", AGENT_BUYER_USERNAME);
    }
}
