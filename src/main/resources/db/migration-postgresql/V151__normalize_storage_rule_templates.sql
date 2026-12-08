alter table filter_config alter column expression type varchar(512);

alter table readme_config alter column expression type varchar(512);

alter table password_config alter column expression type varchar(512);

update filter_config
set match_target = substr(expression, 6, greatest(length(expression) - 9, 0)),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, greatest(length(expression) - 9, 0)))
  and substr(expression, 1, greatest(5, 0)) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, greatest(length(expression) - 9, 0)) = trim(substr(expression, 6, greatest(length(expression) - 9, 0)))
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '/') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '*') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '?') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '{') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '}') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '[') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), ']') = 0;

update filter_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update filter_config
set match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, greatest(length(expression) - 2, 0)) = trim(substr(expression, 1, greatest(length(expression) - 2, 0)))
  and substr(expression, length(expression) - 2, greatest(1, 0)) <> '/'
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '*') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '?') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '{') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '}') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '[') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), ']') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '//') = 0;

update readme_config
set match_target = substr(expression, 6, greatest(length(expression) - 9, 0)),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, greatest(length(expression) - 9, 0)))
  and substr(expression, 1, greatest(5, 0)) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, greatest(length(expression) - 9, 0)) = trim(substr(expression, 6, greatest(length(expression) - 9, 0)))
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '/') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '*') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '?') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '{') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '}') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '[') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), ']') = 0;

update readme_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update readme_config
set match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, greatest(length(expression) - 2, 0)) = trim(substr(expression, 1, greatest(length(expression) - 2, 0)))
  and substr(expression, length(expression) - 2, greatest(1, 0)) <> '/'
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '*') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '?') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '{') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '}') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '[') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), ']') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '//') = 0;

update password_config
set match_target = substr(expression, 6, greatest(length(expression) - 9, 0)),
    match_mode = 'FOLDER_NAME_CONTAINS',
    expression = ('/{,**/}' || substr(expression, 5))
where (match_mode is null or match_mode = 'FOLDER_NAME_CONTAINS')
  and (match_target is null or match_target = substr(expression, 6, greatest(length(expression) - 9, 0)))
  and substr(expression, 1, greatest(5, 0)) = '/**/*'
  and substr(expression, length(expression) - 3) = '*/**'
  and length(expression) > 9
  and substr(expression, 6, greatest(length(expression) - 9, 0)) = trim(substr(expression, 6, greatest(length(expression) - 9, 0)))
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '/') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '*') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '?') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '{') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '}') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), '[') = 0
  and strpos(substr(expression, 6, greatest(length(expression) - 9, 0)), ']') = 0;

update password_config
set match_target = '/',
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = '/{,*}'
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = '/')
  and expression = '/*';

update password_config
set match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end,
    match_mode = 'FOLDER_AND_CHILDREN',
    expression = (case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end || '{,/*}')
where (match_mode is null or match_mode = 'FOLDER_AND_CHILDREN')
  and (match_target is null or match_target = case when substr(expression, 1, greatest(1, 0)) = '/' then substr(expression, 1, greatest(length(expression) - 2, 0)) else ('/' || substr(expression, 1, greatest(length(expression) - 2, 0))) end)
  and length(expression) > 2
  and substr(expression, length(expression) - 1) = '/*'
  and substr(expression, 1, greatest(length(expression) - 2, 0)) = trim(substr(expression, 1, greatest(length(expression) - 2, 0)))
  and substr(expression, length(expression) - 2, greatest(1, 0)) <> '/'
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '*') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '?') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '{') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '}') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '[') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), ']') = 0
  and strpos(substr(expression, 1, greatest(length(expression) - 2, 0)), '//') = 0;

update filter_config
set match_target = substr(expression, 7),
    match_mode = 'FILE_EXTENSION',
    expression = ('/{,**/}*.' || substr(expression, 7))
where (match_mode is null or match_mode = 'FILE_EXTENSION')
  and (match_target is null or match_target = substr(expression, 7))
  and substr(expression, 1, greatest(6, 0)) = '/**/*.'
  and length(expression) > 6
  and substr(expression, 7) = trim(substr(expression, 7))
  and strpos(substr(expression, 7), '/') = 0
  and strpos(substr(expression, 7), '*') = 0
  and strpos(substr(expression, 7), '?') = 0
  and strpos(substr(expression, 7), '{') = 0
  and strpos(substr(expression, 7), '}') = 0
  and strpos(substr(expression, 7), '[') = 0
  and strpos(substr(expression, 7), ']') = 0
  and strpos(substr(expression, 7), '.') = 0;

update filter_config
set match_target = substr(expression, 6),
    match_mode = 'FILE_EXTENSION',
    expression = ('/{,**/}*.' || substr(expression, 6))
where (match_mode is null or match_mode = 'FILE_EXTENSION')
  and (match_target is null or match_target = substr(expression, 6))
  and substr(expression, 1, greatest(5, 0)) = '**/*.'
  and length(expression) > 5
  and substr(expression, 6) = trim(substr(expression, 6))
  and strpos(substr(expression, 6), '/') = 0
  and strpos(substr(expression, 6), '*') = 0
  and strpos(substr(expression, 6), '?') = 0
  and strpos(substr(expression, 6), '{') = 0
  and strpos(substr(expression, 6), '}') = 0
  and strpos(substr(expression, 6), '[') = 0
  and strpos(substr(expression, 6), ']') = 0
  and strpos(substr(expression, 6), '.') = 0;
