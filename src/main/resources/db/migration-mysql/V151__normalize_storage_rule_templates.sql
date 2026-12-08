alter table filter_config modify column expression varchar(512) null comment '路径表达式';

alter table readme_config modify column expression varchar(512) null comment '路径表达式';

alter table password_config modify column expression varchar(512) null comment '路径表达式';

update filter_config
set match_target = substr(expression, 6, char_length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = concat('/{,**/}', substr(expression, 5))
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_NAME_CONTAINS' as binary))
  and (match_target is null or cast(match_target as binary) = cast(substr(expression, 6, char_length(expression) - 9) as binary))
  and cast(substr(expression, 1, 5) as binary) = cast('/**/*' as binary)
  and cast(substr(expression, char_length(expression) - 3) as binary) = cast('*/**' as binary)
  and char_length(expression) > 9
  and cast(substr(expression, 6, char_length(expression) - 9) as binary) = cast(trim(substr(expression, 6, char_length(expression) - 9)) as binary)
  and instr(substr(expression, 6, char_length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), ']') = 0;

update filter_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast('/' as binary))
  and cast(expression as binary) = cast('/*' as binary);

update filter_config
set match_target = case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = concat(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end, '{,/*}')
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end as binary))
  and char_length(expression) > 2
  and cast(substr(expression, char_length(expression) - 1) as binary) = cast('/*' as binary)
  and cast(substr(expression, 1, char_length(expression) - 2) as binary) = cast(trim(substr(expression, 1, char_length(expression) - 2)) as binary)
  and substr(expression, char_length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, char_length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '//') = 0;

update readme_config
set match_target = substr(expression, 6, char_length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = concat('/{,**/}', substr(expression, 5))
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_NAME_CONTAINS' as binary))
  and (match_target is null or cast(match_target as binary) = cast(substr(expression, 6, char_length(expression) - 9) as binary))
  and cast(substr(expression, 1, 5) as binary) = cast('/**/*' as binary)
  and cast(substr(expression, char_length(expression) - 3) as binary) = cast('*/**' as binary)
  and char_length(expression) > 9
  and cast(substr(expression, 6, char_length(expression) - 9) as binary) = cast(trim(substr(expression, 6, char_length(expression) - 9)) as binary)
  and instr(substr(expression, 6, char_length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), ']') = 0;

update readme_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast('/' as binary))
  and cast(expression as binary) = cast('/*' as binary);

update readme_config
set match_target = case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = concat(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end, '{,/*}')
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end as binary))
  and char_length(expression) > 2
  and cast(substr(expression, char_length(expression) - 1) as binary) = cast('/*' as binary)
  and cast(substr(expression, 1, char_length(expression) - 2) as binary) = cast(trim(substr(expression, 1, char_length(expression) - 2)) as binary)
  and substr(expression, char_length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, char_length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '//') = 0;

update password_config
set match_target = substr(expression, 6, char_length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = concat('/{,**/}', substr(expression, 5))
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_NAME_CONTAINS' as binary))
  and (match_target is null or cast(match_target as binary) = cast(substr(expression, 6, char_length(expression) - 9) as binary))
  and cast(substr(expression, 1, 5) as binary) = cast('/**/*' as binary)
  and cast(substr(expression, char_length(expression) - 3) as binary) = cast('*/**' as binary)
  and char_length(expression) > 9
  and cast(substr(expression, 6, char_length(expression) - 9) as binary) = cast(trim(substr(expression, 6, char_length(expression) - 9)) as binary)
  and instr(substr(expression, 6, char_length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, char_length(expression) - 9), ']') = 0;

update password_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast('/' as binary))
  and cast(expression as binary) = cast('/*' as binary);

update password_config
set match_target = case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = concat(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end, '{,/*}')
where (match_mode is null or cast(match_mode as binary) = cast('FOLDER_AND_CHILDREN' as binary))
  and (match_target is null or cast(match_target as binary) = cast(case when cast(substr(expression, 1, 1) as binary) = cast('/' as binary) then substr(expression, 1, char_length(expression) - 2) else concat('/', substr(expression, 1, char_length(expression) - 2)) end as binary))
  and char_length(expression) > 2
  and cast(substr(expression, char_length(expression) - 1) as binary) = cast('/*' as binary)
  and cast(substr(expression, 1, char_length(expression) - 2) as binary) = cast(trim(substr(expression, 1, char_length(expression) - 2)) as binary)
  and substr(expression, char_length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, char_length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, char_length(expression) - 2), '//') = 0;

update filter_config
set match_target = substr(expression, 7),
    match_mode = 'FILE_EXTENSION',
    expression = concat('/{,**/}*.', substr(expression, 7))
where (match_mode is null or cast(match_mode as binary) = cast('FILE_EXTENSION' as binary))
  and (match_target is null or cast(match_target as binary) = cast(substr(expression, 7) as binary))
  and cast(substr(expression, 1, 6) as binary) = cast('/**/*.' as binary)
  and char_length(expression) > 6
  and cast(substr(expression, 7) as binary) = cast(trim(substr(expression, 7)) as binary)
  and instr(substr(expression, 7), '/') = 0
  and instr(substr(expression, 7), '*') = 0
  and instr(substr(expression, 7), '?') = 0
  and instr(substr(expression, 7), '{') = 0
  and instr(substr(expression, 7), '}') = 0
  and instr(substr(expression, 7), '[') = 0
  and instr(substr(expression, 7), ']') = 0
  and instr(substr(expression, 7), '.') = 0;

update filter_config
set match_target = substr(expression, 6),
    match_mode = 'FILE_EXTENSION',
    expression = concat('/{,**/}*.', substr(expression, 6))
where (match_mode is null or cast(match_mode as binary) = cast('FILE_EXTENSION' as binary))
  and (match_target is null or cast(match_target as binary) = cast(substr(expression, 6) as binary))
  and cast(substr(expression, 1, 5) as binary) = cast('**/*.' as binary)
  and char_length(expression) > 5
  and cast(substr(expression, 6) as binary) = cast(trim(substr(expression, 6)) as binary)
  and instr(substr(expression, 6), '/') = 0
  and instr(substr(expression, 6), '*') = 0
  and instr(substr(expression, 6), '?') = 0
  and instr(substr(expression, 6), '{') = 0
  and instr(substr(expression, 6), '}') = 0
  and instr(substr(expression, 6), '[') = 0
  and instr(substr(expression, 6), ']') = 0
  and instr(substr(expression, 6), '.') = 0;
