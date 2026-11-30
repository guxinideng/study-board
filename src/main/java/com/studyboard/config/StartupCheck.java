package com.studyboard.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 启动时检查必填配置，没配密码就直接拒绝启动，免得网页裸奔 */
@Component
public class StartupCheck implements ApplicationRunner {
    private final BoardProperties board;

    public StartupCheck(BoardProperties board) {
        this.board = board;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (board.password() == null || board.password().length() < 6) {
            throw new IllegalStateException("BOARD_PASSWORD 没设或少于 6 位");
        }
        if (board.secret() == null || board.secret().length() < 32) {
            throw new IllegalStateException("BOARD_SECRET 没设或少于 32 位，用 openssl rand -hex 32 生成一个");
        }
    }
}
