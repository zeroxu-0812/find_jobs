package com.getjobs.worker.foreign;

import java.util.List;

/**
 * 外资企业岗位渠道：公开 ATS Job Board API，无需登录、不做登录态爬取。
 * 每个 provider 把一家公司的 board 拉下来并标准化成 {@link ForeignJobPosting}。
 */
public interface ForeignBoardProvider {

    /** greenhouse / lever / ashby，与 foreign_board.provider 对应 */
    String providerName();

    /**
     * 拉取某个 board 的全部在招岗位。
     *
     * @param boardToken ATS 路径里的公司标识
     * @param companyName 展示用公司名（渠道不返回公司名时用它兜底）
     * @throws Exception 网络失败、HTTP 非 200、响应解析失败都直接抛，
     *                   由同步服务记录到 board 的 last_error 并继续其他渠道
     */
    List<ForeignJobPosting> fetchJobs(String boardToken, String companyName) throws Exception;
}
