update filter_config
set match_target = substr(expression, 6, length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, length(expression) - 9))
  and substr(expression, 1, 5) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, length(expression) - 9) = trim(substr(expression, 6, length(expression) - 9))
  and instr(substr(expression, 6, length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, length(expression) - 9), ']') = 0;

update filter_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update filter_config
set match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, length(expression) - 2) = trim(substr(expression, 1, length(expression) - 2))
  and substr(expression, length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, length(expression) - 2), '//') = 0;

update readme_config
set match_target = substr(expression, 6, length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, length(expression) - 9))
  and substr(expression, 1, 5) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, length(expression) - 9) = trim(substr(expression, 6, length(expression) - 9))
  and instr(substr(expression, 6, length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, length(expression) - 9), ']') = 0;

update readme_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update readme_config
set match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, length(expression) - 2) = trim(substr(expression, 1, length(expression) - 2))
  and substr(expression, length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, length(expression) - 2), '//') = 0;

update password_config
set match_target = substr(expression, 6, length(expression) - 9),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, length(expression) - 9))
  and substr(expression, 1, 5) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, length(expression) - 9) = trim(substr(expression, 6, length(expression) - 9))
  and instr(substr(expression, 6, length(expression) - 9), '/') = 0
  and instr(substr(expression, 6, length(expression) - 9), '*') = 0
  and instr(substr(expression, 6, length(expression) - 9), '?') = 0
  and instr(substr(expression, 6, length(expression) - 9), '{') = 0
  and instr(substr(expression, 6, length(expression) - 9), '}') = 0
  and instr(substr(expression, 6, length(expression) - 9), '[') = 0
  and instr(substr(expression, 6, length(expression) - 9), ']') = 0;

update password_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update password_config
set match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, 1) = '/' then substr(expression, 1, length(expression) - 2) else ('/' || substr(expression, 1, length(expression) - 2)) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, length(expression) - 2) = trim(substr(expression, 1, length(expression) - 2))
  and substr(expression, length(expression) - 2, 1) <> '/'
  and instr(substr(expression, 1, length(expression) - 2), '*') = 0
  and instr(substr(expression, 1, length(expression) - 2), '?') = 0
  and instr(substr(expression, 1, length(expression) - 2), '{') = 0
  and instr(substr(expression, 1, length(expression) - 2), '}') = 0
  and instr(substr(expression, 1, length(expression) - 2), '[') = 0
  and instr(substr(expression, 1, length(expression) - 2), ']') = 0
  and instr(substr(expression, 1, length(expression) - 2), '//') = 0;

update filter_config
set match_target = substr(expression, 7),
    match_mode = 'FILE_EXTENSION',
    expression = ('/{,**/}*.' || substr(expression, 7))
where (match_mode is null or match_mode = 'FILE_EXTENSION')
  and (match_target is null or match_target = substr(expression, 7))
  and substr(expression, 1, 6) = '/**/*.'
  and length(expression) > 6
  and substr(expression, 7) = trim(substr(expression, 7))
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
    expression = ('/{,**/}*.' || substr(expression, 6))
where (match_mode is null or match_mode = 'FILE_EXTENSION')
  and (match_target is null or match_target = substr(expression, 6))
  and substr(expression, 1, 5) = '**/*.'
  and length(expression) > 5
  and substr(expression, 6) = trim(substr(expression, 6))
  and instr(substr(expression, 6), '/') = 0
  and instr(substr(expression, 6), '*') = 0
  and instr(substr(expression, 6), '?') = 0
  and instr(substr(expression, 6), '{') = 0
  and instr(substr(expression, 6), '}') = 0
  and instr(substr(expression, 6), '[') = 0
  and instr(substr(expression, 6), ']') = 0
  and instr(substr(expression, 6), '.') = 0;
