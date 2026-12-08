INSERT INTO `system_config` (`name`, `title`, `value`)
VALUES ('emailLoginEnabled', '是否允许用户通过邮箱验证码登录', 'false');

INSERT INTO `mail_template` (`type`, `subject`, `html_content`, `text_content`)
VALUES ('LOGIN_CODE', '{{siteName}} 登录验证码',
        '<p>您正在登录 {{siteName}}。本次登录验证码为 <strong>{{code}}</strong>，{{expireMinutes}} 分钟内有效。</p><p>请勿将验证码转发给他人。</p>',
        '您正在登录 {{siteName}}。验证码为 {{code}}，{{expireMinutes}} 分钟内有效。请勿将验证码转发给他人。');
