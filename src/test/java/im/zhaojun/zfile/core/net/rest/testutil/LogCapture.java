package im.zhaojun.zfile.core.net.rest.testutil;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 日志捕获工具，用于测试日志输出。
 *
 * <p>通过动态添加 Logback ListAppender 实现日志捕获，
 * 支持按级别过滤、关键字搜索等功能。</p>
 *
 * <p>使用示例：</p>
 * <pre>{@code
 * try (LogCapture capture = LogCapture.forClass(MyClass.class)) {
 *     // 执行会产生日志的代码
 *     myService.doSomething();
 *
 *     // 验证日志
 *     assertThat(capture.contains("expected message")).isTrue();
 * }
 * }</pre>
 */
public class LogCapture implements AutoCloseable {

    private final ListAppender<ILoggingEvent> appender;

    private final Logger logger;

    private final boolean originalAdditive;

    private LogCapture(Class<?> clazz) {
        this.logger = (Logger) LoggerFactory.getLogger(clazz);
        this.originalAdditive = logger.isAdditive();
        this.appender = new ListAppender<>();
        this.appender.start();
        this.logger.addAppender(appender);
        this.logger.setAdditive(false);
    }

    private LogCapture(String loggerName) {
        this.logger = (Logger) LoggerFactory.getLogger(loggerName);
        this.originalAdditive = logger.isAdditive();
        this.appender = new ListAppender<>();
        this.appender.start();
        this.logger.addAppender(appender);
        this.logger.setAdditive(false);
    }

    /**
     * 为指定类创建日志捕获器。
     *
     * @param clazz 要捕获日志的类
     * @return 日志捕获器实例
     */
    public static LogCapture forClass(Class<?> clazz) {
        return new LogCapture(clazz);
    }

    /**
     * 为指定 logger 名称创建日志捕获器。
     *
     * @param loggerName logger 名称
     * @return 日志捕获器实例
     */
    public static LogCapture forLogger(String loggerName) {
        return new LogCapture(loggerName);
    }

    /**
     * 获取所有捕获的日志事件。
     *
     * @return 日志事件列表
     */
    public List<ILoggingEvent> getEvents() {
        return appender.list;
    }

    /**
     * 获取所有捕获的日志消息。
     *
     * @return 日志消息列表
     */
    public List<String> getMessages() {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    /**
     * 获取指定级别的日志消息。
     *
     * @param level 日志级别
     * @return 匹配级别的日志消息列表
     */
    public List<String> getMessages(Level level) {
        return appender.list.stream()
                .filter(event -> event.getLevel().equals(level))
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    /**
     * 获取指定级别及以上的日志消息。
     *
     * @param level 最低日志级别
     * @return 匹配级别的日志消息列表
     */
    public List<String> getMessagesAtLeast(Level level) {
        return appender.list.stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(level))
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    /**
     * 检查是否存在包含指定关键字的日志。
     *
     * @param keyword 关键字
     * @return 是否存在匹配的日志
     */
    public boolean contains(String keyword) {
        return appender.list.stream()
                .anyMatch(event -> event.getFormattedMessage().contains(keyword));
    }

    /**
     * 检查是否存在指定级别且包含关键字的日志。
     *
     * @param level   日志级别
     * @param keyword 关键字
     * @return 是否存在匹配的日志
     */
    public boolean contains(Level level, String keyword) {
        return appender.list.stream()
                .filter(event -> event.getLevel().equals(level))
                .anyMatch(event -> event.getFormattedMessage().contains(keyword));
    }

    /**
     * 检查是否存在匹配正则表达式的日志。
     *
     * @param regex 正则表达式
     * @return 是否存在匹配的日志
     */
    public boolean matches(String regex) {
        return appender.list.stream()
                .anyMatch(event -> event.getFormattedMessage().matches(regex));
    }

    /**
     * 获取第一条包含关键字的日志消息。
     *
     * @param keyword 关键字
     * @return 匹配的日志消息，未找到返回 null
     */
    public String findFirst(String keyword) {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(msg -> msg.contains(keyword))
                .findFirst()
                .orElse(null);
    }

    /**
     * 获取所有包含关键字的日志消息。
     *
     * @param keyword 关键字
     * @return 匹配的日志消息列表
     */
    public List<String> findAll(String keyword) {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(msg -> msg.contains(keyword))
                .collect(Collectors.toList());
    }

    /**
     * 获取捕获的日志数量。
     *
     * @return 日志数量
     */
    public int size() {
        return appender.list.size();
    }

    /**
     * 检查是否没有捕获任何日志。
     *
     * @return 是否为空
     */
    public boolean isEmpty() {
        return appender.list.isEmpty();
    }

    /**
     * 清空已捕获的日志。
     */
    public void clear() {
        appender.list.clear();
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        logger.setAdditive(originalAdditive);
        appender.stop();
    }

}