DELETE FROM system_config
WHERE `name` IN ('adminTwoFactorVerify', 'loginVerifySecret');
