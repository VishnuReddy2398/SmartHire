CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE IF NOT EXISTS candidate_profiles (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL UNIQUE,
    email VARCHAR(150) NOT NULL,
    first_name VARCHAR(80) NOT NULL,
    last_name VARCHAR(80) NOT NULL,
    phone VARCHAR(30),
    headline VARCHAR(200),
    summary TEXT,
    skills TEXT,
    experience_years INTEGER,
    current_location VARCHAR(120),
    preferred_locations VARCHAR(300),
    open_to_relocation BOOLEAN NOT NULL DEFAULT TRUE,
    linkedin_url VARCHAR(250),
    github_url VARCHAR(250),
    resume_file_key VARCHAR(300),
    profile_visibility VARCHAR(30) NOT NULL DEFAULT 'RECRUITER_ONLY',
    version BIGINT DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_candidate_user ON candidate_profiles(user_id);
CREATE INDEX IF NOT EXISTS idx_candidate_email ON candidate_profiles(email);

CREATE TABLE IF NOT EXISTS work_experiences (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    profile_id UUID NOT NULL REFERENCES candidate_profiles(id) ON DELETE CASCADE,
    company VARCHAR(150) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description TEXT,
    start_date DATE NOT NULL,
    end_date DATE,
    current BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_work_exp_profile ON work_experiences(profile_id);
