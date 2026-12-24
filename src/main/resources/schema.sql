-- 全量表结构（与历史模板库 getjobs.db 一致）。
-- 全部使用 IF NOT EXISTS：已有数据库启动时是无操作，不会动用户数据；
-- 全新克隆 / 缺表时由 DatabaseInitializer 在启动时自动建齐，不再需要手动下载模板库。

CREATE TABLE IF NOT EXISTS ai (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    introduce TEXT,
    prompt TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS boss_blacklist (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    type VARCHAR(20) NOT NULL,
    value VARCHAR(200) NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS boss_config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    debugger INTEGER DEFAULT 0,
    wait_time INTEGER DEFAULT 10,
    keywords VARCHAR(500),
    city_code VARCHAR(200),
    industry VARCHAR(200),
    job_type VARCHAR(50),
    experience VARCHAR(50),
    degree VARCHAR(200),
    salary VARCHAR(50),
    scale VARCHAR(200),
    stage VARCHAR(200),
    say_hi TEXT,
    expected_salary_min INTEGER,
    expected_salary_max INTEGER,
    enable_ai INTEGER DEFAULT 0,
    send_img_resume INTEGER DEFAULT 0,
    filter_dead_hr INTEGER DEFAULT 1,
    dead_status VARCHAR(200),
    allow_repeat_chat INTEGER NOT NULL DEFAULT 0,
    repeat_chat_messages TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS boss_data (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    encrypt_id TEXT,
    encrypt_user_id TEXT,
    company_name TEXT,
    job_name TEXT,
    salary TEXT,
    location TEXT,
    experience TEXT,
    degree TEXT,
    hr_name TEXT,
    hr_position TEXT,
    hr_active_status TEXT,
    delivery_status TEXT,
    job_description TEXT,
    job_url TEXT,
    recruitment_status TEXT,
    company_address TEXT,
    industry TEXT,
    introduce TEXT,
    financing_stage TEXT,
    company_scale TEXT,
    created_at TEXT,
    updated_at TEXT
);

CREATE TABLE IF NOT EXISTS boss_industry (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name VARCHAR(200),
    code INTEGER,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS boss_option (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    type TEXT NOT NULL,
    name TEXT NOT NULL,
    code TEXT NOT NULL,
    sort_order INTEGER,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    config_key VARCHAR(100) NOT NULL UNIQUE,
    config_value TEXT,
    config_type VARCHAR(50) NOT NULL DEFAULT 'string',
    category VARCHAR(50) NOT NULL DEFAULT 'general',
    description TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cookie (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    platform VARCHAR(50) NOT NULL,
    cookie_value TEXT NOT NULL,
    remark TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS job51_config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    keywords VARCHAR(500),
    job_area VARCHAR(200),
    salary VARCHAR(200),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS job51_data (
    job_id BIGINT PRIMARY KEY,
    job_title VARCHAR(200),
    job_link VARCHAR(300),
    job_salary_text VARCHAR(100),
    job_area VARCHAR(100),
    job_edu_req VARCHAR(50),
    job_exp_req VARCHAR(50),
    job_publish_time VARCHAR(50),
    comp_id BIGINT,
    comp_name VARCHAR(200),
    comp_industry VARCHAR(100),
    comp_scale VARCHAR(50),
    hr_id VARCHAR(64),
    hr_name VARCHAR(50),
    hr_title VARCHAR(100),
    delivered INTEGER DEFAULT 0,
    create_time DATETIME,
    update_time DATETIME
);

CREATE TABLE IF NOT EXISTS job51_option (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    type VARCHAR(50),
    name VARCHAR(100),
    code VARCHAR(100),
    sort_order INTEGER,
    created_at DATETIME,
    updated_at DATETIME
);

CREATE TABLE IF NOT EXISTS liepin_config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    keywords VARCHAR(500),
    city VARCHAR(200),
    salary_code VARCHAR(200),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS liepin_data (
    job_id BIGINT PRIMARY KEY,
    job_title VARCHAR(200),
    job_link VARCHAR(300),
    job_salary_text VARCHAR(100),
    job_area VARCHAR(100),
    job_edu_req VARCHAR(50),
    job_exp_req VARCHAR(50),
    job_publish_time VARCHAR(50),
    comp_id BIGINT,
    comp_name VARCHAR(200),
    comp_industry VARCHAR(100),
    comp_scale VARCHAR(50),
    hr_id VARCHAR(64),
    hr_name VARCHAR(50),
    hr_title VARCHAR(100),
    hr_im_id VARCHAR(64),
    create_time DATETIME,
    update_time DATETIME,
    delivered INTEGER DEFAULT 0
);

CREATE TABLE IF NOT EXISTS liepin_option (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    type TEXT NOT NULL,
    name TEXT NOT NULL,
    code TEXT NOT NULL,
    sort_order INTEGER,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS zhilian_config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    keywords VARCHAR(500),
    city_code VARCHAR(200),
    salary VARCHAR(50),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS zhilian_data (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    job_id VARCHAR(64),
    job_title VARCHAR(200),
    job_link VARCHAR(300),
    salary VARCHAR(100),
    location VARCHAR(100),
    experience VARCHAR(100),
    degree VARCHAR(100),
    company_name VARCHAR(200),
    delivery_status VARCHAR(20) DEFAULT '未投递',
    create_time DATETIME,
    update_time DATETIME
);

CREATE TABLE IF NOT EXISTS zhilian_option (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    type VARCHAR(50),
    name VARCHAR(100),
    code VARCHAR(100),
    sort_order INTEGER,
    created_at DATETIME,
    updated_at DATETIME
);

-- 外资企业岗位（公开 ATS Job Board API 渠道，见 docs/foreign-jobs.md）
CREATE TABLE IF NOT EXISTS foreign_board (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    provider VARCHAR(30) NOT NULL,
    board_token VARCHAR(200) NOT NULL,
    company_name VARCHAR(200) NOT NULL,
    enabled INTEGER NOT NULL DEFAULT 1,
    last_sync_at DATETIME,
    last_error TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (provider, board_token)
);

CREATE TABLE IF NOT EXISTS foreign_job (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    provider VARCHAR(30) NOT NULL,
    external_id VARCHAR(200) NOT NULL,
    board_token VARCHAR(200),
    company VARCHAR(200),
    title VARCHAR(500),
    location VARCHAR(500),
    department VARCHAR(300),
    job_url TEXT,
    apply_url TEXT,
    description TEXT,
    posted_at VARCHAR(64),
    match_score INTEGER,
    match_reason TEXT,
    cover_letter TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'NEW',
    apply_error TEXT,
    applied_at DATETIME,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (provider, external_id)
);

CREATE TABLE IF NOT EXISTS foreign_profile (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    full_name VARCHAR(200),
    email VARCHAR(200),
    phone VARCHAR(100),
    linkedin VARCHAR(500),
    github VARCHAR(500),
    resume_path VARCHAR(1000),
    location VARCHAR(200),
    work_authorization VARCHAR(500),
    notice_period VARCHAR(200),
    salary_expectation VARCHAR(200),
    summary TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS foreign_config (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    include_keywords TEXT,
    exclude_keywords TEXT,
    locations TEXT,
    auto_submit INTEGER NOT NULL DEFAULT 0,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);
