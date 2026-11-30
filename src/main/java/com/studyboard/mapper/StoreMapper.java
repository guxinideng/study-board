package com.studyboard.mapper;

import com.studyboard.model.*;
import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 每日一题、笔记、AI 对话、动手勾选和使用记录的读写 */
@Mapper
public interface StoreMapper {

    // ---- 每日一题 ----
    @Select("SELECT quiz_date, qid, n, question, seen, seen_at FROM quiz_day ORDER BY quiz_date")
    List<QuizDay> listQuiz();

    @Insert("INSERT INTO quiz_day (quiz_date, qid, n, question, seen, seen_at) " +
            "VALUES (#{quizDate}, #{qid}, #{n}, #{question}, #{seen}, #{seenAt}) " +
            "ON DUPLICATE KEY UPDATE qid = VALUES(qid), n = VALUES(n), question = VALUES(question), " +
            "seen = VALUES(seen), seen_at = VALUES(seen_at)")
    void putQuiz(QuizDay q);

    @Update("UPDATE quiz_day SET seen = #{seen}, seen_at = COALESCE(seen_at, #{seenAt}) WHERE quiz_date = #{day}")
    int markQuizSeen(@Param("day") LocalDate day, @Param("seen") boolean seen, @Param("seenAt") LocalDateTime seenAt);

    // ---- 笔记 ----
    @Select("SELECT qid, note, updated_at FROM quiz_note ORDER BY qid")
    List<QuizNote> listNotes();

    @Insert("INSERT INTO quiz_note (qid, note, updated_at) VALUES (#{qid}, #{note}, #{at}) " +
            "ON DUPLICATE KEY UPDATE note = VALUES(note), updated_at = #{at}")
    void putNote(@Param("qid") String qid, @Param("note") String note, @Param("at") LocalDateTime at);

    @Delete("DELETE FROM quiz_note WHERE qid = #{qid}")
    void deleteNote(String qid);

    // ---- AI 对话 ----
    @Select("SELECT qid, turns, updated_at FROM quiz_chat WHERE qid = #{qid}")
    QuizChat getQuizChat(String qid);

    @Insert("INSERT INTO quiz_chat (qid, turns, updated_at) VALUES (#{qid}, #{turns}, #{at}) " +
            "ON DUPLICATE KEY UPDATE turns = VALUES(turns), updated_at = #{at}")
    void putQuizChat(@Param("qid") String qid, @Param("turns") String turns, @Param("at") LocalDateTime at);

    @Select("SELECT n, turns, updated_at FROM lesson_chat WHERE n = #{n}")
    LessonChat getLessonChat(int n);

    @Insert("INSERT INTO lesson_chat (n, turns, updated_at) VALUES (#{n}, #{turns}, #{at}) " +
            "ON DUPLICATE KEY UPDATE turns = VALUES(turns), updated_at = #{at}")
    void putLessonChat(@Param("n") int n, @Param("turns") String turns, @Param("at") LocalDateTime at);

    @Select("SELECT turns FROM ai_chat WHERE id = #{id}")
    String getAiChatTurns(String id);

    @Select("SELECT updated_at FROM ai_chat WHERE id = #{id}")
    LocalDateTime getAiChatTime(String id);

    @Insert("INSERT INTO ai_chat (id, turns, updated_at) VALUES (#{id}, #{turns}, #{at}) " +
            "ON DUPLICATE KEY UPDATE turns = VALUES(turns), updated_at = #{at}")
    void putAiChat(@Param("id") String id, @Param("turns") String turns, @Param("at") LocalDateTime at);

    @Select("SELECT memory FROM ai_memory WHERE id = #{id}")
    String getAiMemory(String id);

    @Insert("INSERT INTO ai_memory (id, memory, updated_at) VALUES (#{id}, #{memory}, #{at}) " +
            "ON DUPLICATE KEY UPDATE memory = VALUES(memory), updated_at = #{at}")
    void putAiMemory(@Param("id") String id, @Param("memory") String memory, @Param("at") LocalDateTime at);

    // ---- 每晚总结 ----
    @Select("SELECT asks FROM ai_daily WHERE summary_date = #{day}")
    Integer getDailySummaryAsks(LocalDate day);

    @Insert("INSERT INTO ai_daily (summary_date, asks, summary, updated_at) VALUES (#{day}, #{asks}, #{summary}, #{at}) " +
            "ON DUPLICATE KEY UPDATE asks = VALUES(asks), summary = VALUES(summary), updated_at = #{at}")
    void putDailySummary(@Param("day") LocalDate day, @Param("asks") int asks, @Param("summary") String summary, @Param("at") LocalDateTime at);

    // ---- 给 AI 查历史 ----
    @Select("SELECT qid, turns, updated_at FROM quiz_chat WHERE updated_at >= #{from} AND updated_at < #{to} ORDER BY updated_at")
    List<QuizChat> quizChatsBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("SELECT n, turns, updated_at FROM lesson_chat WHERE updated_at >= #{from} AND updated_at < #{to} ORDER BY updated_at")
    List<LessonChat> lessonChatsBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // ---- 动手勾选 ----
    @Select("SELECT n, done_items, updated_at FROM lesson_hands ORDER BY n")
    List<LessonHands> listHands();

    @Insert("INSERT INTO lesson_hands (n, done_items, updated_at) VALUES (#{n}, #{items}, #{at}) " +
            "ON DUPLICATE KEY UPDATE done_items = VALUES(done_items), updated_at = #{at}")
    void putHands(@Param("n") int n, @Param("items") String items, @Param("at") LocalDateTime at);

    @Delete("DELETE FROM lesson_hands WHERE n = #{n}")
    void deleteHands(int n);

    // ---- 使用记录 ----
    @Insert("INSERT IGNORE INTO event_log (id, ev_date, ev_time, kind, n, qid, detail) " +
            "VALUES (#{id}, #{evDate}, #{evTime}, #{kind}, #{n}, #{qid}, #{detail})")
    void addEvent(EventRow e);

    @Select("SELECT id, ev_date, ev_time, kind, n, qid, detail FROM event_log WHERE ev_date = #{day} ORDER BY ev_time")
    List<EventRow> listEvents(LocalDate day);
}
