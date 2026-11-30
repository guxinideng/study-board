package com.studyboard.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/** 防止被人反复试密码：15 分钟内输错 10 次，就暂停登录到窗口过去为止 */
@Service
public class LoginLimiter {
    private static final int MAX_FAILURES = 10;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final Deque<Instant> failures = new ArrayDeque<>();

    public synchronized boolean blocked() {
        prune();
        return failures.size() >= MAX_FAILURES;
    }

    public synchronized void recordFailure() {
        prune();
        failures.addLast(Instant.now());
    }

    public synchronized void reset() {
        failures.clear();
    }

    private void prune() {
        Instant cutoff = Instant.now().minus(WINDOW);
        while (!failures.isEmpty() && failures.peekFirst().isBefore(cutoff)) {
            failures.pollFirst();
        }
    }
}
