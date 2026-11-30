-- 课程目录：200 节的标题和时长（data.sql 填）
CREATE TABLE IF NOT EXISTS lesson (
    n        INT          NOT NULL PRIMARY KEY COMMENT '第几节',
    title    VARCHAR(100) NOT NULL COMMENT '标题',
    duration VARCHAR(8)   NOT NULL COMMENT '时长 mm:ss'
);

-- 打卡记录：有这一行就算学完了
CREATE TABLE IF NOT EXISTS lesson_done (
    n          INT      NOT NULL PRIMARY KEY COMMENT '第几节',
    done_date  DATE     NULL COMMENT '学完日期，之前批量补的没有日期',
    updated_at DATETIME NOT NULL COMMENT '最后修改时间'
);

-- 设置：目前只有每周目标
CREATE TABLE IF NOT EXISTS board_setting (
    k VARCHAR(32)  NOT NULL PRIMARY KEY,
    v VARCHAR(255) NOT NULL
);

-- 每日一题：每天出了哪道题、翻没翻过答案
CREATE TABLE IF NOT EXISTS quiz_day (
    quiz_date DATE         NOT NULL PRIMARY KEY COMMENT '哪天',
    qid       VARCHAR(16)  NOT NULL COMMENT '题号',
    n         INT          NOT NULL COMMENT '出自第几节',
    question  VARCHAR(255) NOT NULL COMMENT '题目',
    seen      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '翻过答案没有',
    seen_at   DATETIME     NULL COMMENT '第一次翻看的时间'
);

-- 每道题自己记的笔记
CREATE TABLE IF NOT EXISTS quiz_note (
    qid        VARCHAR(16) NOT NULL PRIMARY KEY,
    note       TEXT        NOT NULL,
    updated_at DATETIME    NOT NULL
);

-- 每道题、每节课问 AI 的对话，turns 是 JSON 数组：[{role, content, show?}]
CREATE TABLE IF NOT EXISTS quiz_chat (
    qid        VARCHAR(16) NOT NULL PRIMARY KEY,
    turns      MEDIUMTEXT  NOT NULL,
    updated_at DATETIME    NOT NULL
);
CREATE TABLE IF NOT EXISTS lesson_chat (
    n          INT        NOT NULL PRIMARY KEY,
    turns      MEDIUMTEXT NOT NULL,
    updated_at DATETIME   NOT NULL
);

-- “AI”页面的对话
CREATE TABLE IF NOT EXISTS ai_chat (
    id         VARCHAR(16) NOT NULL PRIMARY KEY,
    turns      MEDIUMTEXT  NOT NULL,
    updated_at DATETIME    NOT NULL
);

-- 每一项最后一次改动的时间（删掉的也留着）：两边对不上时按最新的算。
-- changed_at 是按服务器时钟换算的毫秒数；device_at 是那台设备自己记的时间，同一台设备之间比这个
CREATE TABLE IF NOT EXISTS change_stamp (
    item       VARCHAR(80) NOT NULL PRIMARY KEY,
    changed_at BIGINT      NOT NULL,
    device     VARCHAR(40) NOT NULL,
    device_at  BIGINT      NOT NULL
);

-- AI 页更早的对话压缩成的记忆（不进每晚汇总）
CREATE TABLE IF NOT EXISTS ai_memory (
    id         VARCHAR(16) NOT NULL PRIMARY KEY,
    memory     TEXT        NOT NULL,
    updated_at DATETIME    NOT NULL
);

-- 每晚 AI 对当天的总结（同时按天存成服务器上的文件，并附到推送的汇总页）；当天没问过 AI 就没有这一行。asks 是总结时当天问过几次
CREATE TABLE IF NOT EXISTS ai_daily (
    summary_date DATE     NOT NULL PRIMARY KEY,
    asks         INT      NOT NULL,
    summary      TEXT     NOT NULL,
    updated_at   DATETIME NOT NULL
);

-- 详情页里“动手”勾上了哪几条
CREATE TABLE IF NOT EXISTS lesson_hands (
    n          INT          NOT NULL PRIMARY KEY,
    done_items VARCHAR(255) NOT NULL COMMENT '勾上的条目序号，逗号分隔',
    updated_at DATETIME     NOT NULL
);

-- 使用记录：打开页面、看了哪节详情、翻了哪道题、问了 AI 什么、打卡等，每个动作一行
CREATE TABLE IF NOT EXISTS event_log (
    id      VARCHAR(40)  NOT NULL PRIMARY KEY COMMENT '网页生成的编号，重发也只记一次',
    ev_date DATE         NOT NULL COMMENT '哪天（北京时间）',
    ev_time DATETIME(3)  NOT NULL COMMENT '什么时候（北京时间）',
    kind    VARCHAR(16)  NOT NULL COMMENT 'open/show/hide/lesson/qpage/flip/ask/check/redate/uncheck/hand/unhand',
    n       INT          NULL COMMENT '相关的第几节',
    qid     VARCHAR(16)  NULL COMMENT '相关的题号',
    detail  VARCHAR(600) NULL COMMENT '问 AI 的话、打卡日期、动手条目序号',
    INDEX idx_event_date (ev_date)
);
