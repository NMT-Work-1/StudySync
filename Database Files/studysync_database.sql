-- StudySync database setup

create database if not exists studysync;

-- Select the database we will use for StudySync
use studysync;

-- Stores account info for each user
create table users (
	user_id int primary key auto_increment,
	username varchar(50) not null unique, 
	email varchar(100) not null unique,
	password_hash varchar(255) not null,
	study_start_time time default '09:00:00',
	study_end_time time default '21:00:00'
);

-- Store tasks created by users
create table tasks (
	task_id int primary key auto_increment,
	user_id int not null,
	title varchar(150) not null,
	description text,
	due_date DATETIME, 
	status varchar(20) not null default 'Pending',
	is_immediate boolean not null default false,
	duration_estimate int null,
	parent_task_id int null,
	priority varchar(10) not null default 'Medium',

	-- Links each task to the user who created it
	foreign key (user_id) references users(user_id),
	-- Links subtasks to their parent task
	foreign key (parent_task_id) references tasks(task_id)
);

-- brain dump: multiple saved notes per user
-- create, edit, categorize, tag, favorite, and delete notes
-- load saved notes when the user returns

	create table brain_dumps (
	    dump_id int primary key auto_increment,
	    user_id int not null,
	    title varchar(150) not null default 'Untitled note',
	    content text not null,
	    category varchar(50) default 'Other',
	    tags text,
	    favorite boolean default false,
	    created_at timestamp not null default current_timestamp,
	    updated_at timestamp not null default current_timestamp
	        on update current_timestamp,
	    foreign key (user_id) references users(user_id)
	);


-- stores every tool call made by the ai agent
create table agent_logs (
    log_id int primary key auto_increment,
    user_id int not null,
    tool_name varchar(100) not null,
    input json,
    output json,
    created_at timestamp not null default current_timestamp,

    foreign key (user_id) references users(user_id),

    index idx_agent_logs_user (user_id),
    index idx_agent_logs_tool (tool_name),
    index idx_agent_logs_created (created_at)
);

-- Stores user and AI agent conversation history
create table agent_messages (
    message_id int auto_increment primary key,
    user_id int not null,
    role varchar(20) not null,
    content text not null,
    created_at timestamp default CURRENT_TIMESTAMP(),

    foreign key (user_id)
        references users(user_id)
        on delete cascade 
);

-- stores calendar events scheduled by users
create table calendar_events (
	event_id int primary key auto_increment,
	user_id int not null,
	task_id int null,
	title varchar(255) not null,
	start_time datetime not null,
	end_time datetime not null,
	created_at timestamp not null default current_timestamp,
	
	foreign key (user_id) references users(user_id),
	foreign key (task_id) references tasks(task_id),
	
	index idx_calendar_user_time (user_id, start_time, end_time)
);

-- Sample data for testing and initial database setup

-- Sample user
insert into users (username, email, password_hash)
values ('testuser', 'test@example.com', 'temporary');

set @demo_user_id = last_insert_id();

-- Sample parent task
insert into tasks (user_id, title, description, status, is_immediate, duration_estimate,
    priority)
values (
    @demo_user_id,
    'Finish StudySync backend',
    'Complete and test the backend integration.',
    'Pending',
    true,
    60,
    'High'
);

set @parent_task_id = last_insert_id();

-- Sample subtasks
insert into tasks (user_id, title, description, duration_estimate, parent_task_id, priority)
values
    (@demo_user_id,
    'Test task retrieval',
    'Verify task retrieval using JDBC.',
    30,
    @parent_task_id,
    'Medium'),
    (@demo_user_id,
    'Test agent tool endpoints',
    'Verify the agent can execute its tools.',
    45,
    @parent_task_id,
    'Medium');

-- Sample Brain Dump notes
insert into brain_dumps (user_id, title, content, category, tags, favorite)
values (
    @demo_user_id,
    'StudySync Project',
    'Finish the database and connect the agent tools.',
    'Study',
    '["backend", "project"]',
    true),
	(@demo_user_id,
    'Presentation Ideas',
    'Prepare the agent demonstration and explain the system architecture.',
    'Ideas',
    '["presentation"]',
    false);

-- Sample agent log
insert into agent_logs (user_id, tool_name, input, output)
values (
    @demo_user_id,
    'CREATE_MICROTASK',
    '{"goal": "Finish StudySync backend"}',
    '{"result": "Created sample micro-tasks"}'
);

-- Sample agent conversation
insert into agent_messages (user_id, role, content)
values (
    @demo_user_id,
    'user',
    'Help me finish my StudySync backend.'),
	(
    @demo_user_id,
    'assistant',
    'I can break your goal into smaller tasks and help schedule them.'
	);

-- Sample calendar event
insert into calendar_events (user_id, task_id, title, start_time, end_time)
values (
    @demo_user_id,
    @parent_task_id,
    'Review StudySync backend',
    '2026-12-02 09:00:00',
    '2026-12-02 10:00:00'
);




