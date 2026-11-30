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
