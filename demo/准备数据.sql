-- 造两个库：shop_old 是旧库，shop_new 是「迁坏了」的新库。数据全是编的。
DROP DATABASE IF EXISTS shop_old; DROP DATABASE IF EXISTS shop_new;
CREATE DATABASE shop_old CHARACTER SET utf8mb4; CREATE DATABASE shop_new CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'checker'@'localhost' IDENTIFIED BY 'demo-only';
GRANT SELECT ON shop_old.* TO 'checker'@'localhost'; GRANT SELECT ON shop_new.* TO 'checker'@'localhost';

SET time_zone = '+08:00';
USE shop_old;
CREATE TABLE users (id INT PRIMARY KEY, nick VARCHAR(50), email VARCHAR(100), vip TINYINT(1), created_at DATETIME, updated_at DATETIME);
INSERT INTO users VALUES
 (1,'小满','a@example.com',1,'2025-03-01 08:00:00','2026-12-01 00:00:00'),
 (2,'阿笠🍉',NULL,0,'2025-03-02 23:30:00','2026-12-01 00:00:00'),
 (3,'一个名字特别特别长的用户','c@example.com',2,'2025-03-03 10:00:00','2026-12-01 00:00:00'),
 (4,'老王 ','d@example.com',0,'2025-03-04 10:00:00','2026-12-01 00:00:00'),
 (10,'十号','e@example.com',0,'2025-03-05 10:00:00','2026-12-01 00:00:00');
CREATE TABLE orders (order_no VARCHAR(32) PRIMARY KEY, user_id INT, amount DECIMAL(10,2), paid_at DATETIME, remark TEXT);
INSERT INTO orders VALUES
 ('D001',1,128.00,'2026-12-25 09:12:03',NULL),
 ('D002',2,59.95,'2026-12-25 09:40:11','送人的'),
 ('d003',3,1280.00,'2026-12-25 10:05:27',NULL),
 ('D004',4,35.50,NULL,'');
CREATE TABLE order_items (order_no VARCHAR(32), seq INT, sku VARCHAR(50), qty INT, PRIMARY KEY (order_no, seq));
INSERT INTO order_items VALUES ('D001',1,'台灯',1),('D001',2,'灯泡',2),('D001',10,'贴纸',1),('D002',1,'袜子',3);
CREATE TABLE coupons (id BIGINT PRIMARY KEY, title VARCHAR(50));
INSERT INTO coupons VALUES (1,'满100减20');
CREATE TABLE op_log (user_id INT, action VARCHAR(20), at DATETIME);
INSERT INTO op_log VALUES (1,'登录','2026-12-25 09:00:00'),(1,'登录','2026-12-25 09:00:00');
CREATE TABLE regions (id INT PRIMARY KEY, name VARCHAR(20), area DECIMAL(10,2), opened DATE, stamp TIMESTAMP NULL, photo BLOB);
-- 各种少见的类型和边界值，迁过去应该一模一样
CREATE TABLE odd_types (k TINYINT(1) PRIMARY KEY, y YEAR, t TIME, d DATETIME(6), b BIT(64), f DOUBLE, big BIGINT UNSIGNED, j JSON, bin VARBINARY(8));
INSERT INTO odd_types VALUES
 (1,2026,'100:00:00','2026-12-25 10:00:00.123456',18446744073709551615,0.1,18446744073709551615,'{"a": 1}',x'00FF'),
 (2,1999,'-00:00:01',NULL,b'0',1e300,0,NULL,''),
 (3,NULL,'10:00:00',NULL,NULL,NULL,NULL,NULL,NULL);
SET sql_mode = '';
INSERT INTO regions VALUES (1,'东区',1.50,'0000-00-00','2026-12-25 00:00:00',x'00FF'),(2,'西区',0.00,'2026-01-01',NULL,NULL);
SET sql_mode = DEFAULT;

USE shop_new;
-- 昵称变短、表情丢了、NULL 变空字符串、时间差 8 小时、末尾空格没了；少了 10 号、多了 11 号
CREATE TABLE users (id BIGINT PRIMARY KEY, nick VARCHAR(10), email VARCHAR(100), vip TINYINT(1), created_at DATETIME(3), updated_at DATETIME, level INT DEFAULT 0);
INSERT INTO users (id,nick,email,vip,created_at,updated_at) VALUES
 (1,'小满','a@example.com',1,'2025-03-01 08:00:00','2026-12-26 00:00:00'),
 (2,'阿笠?','',0,'2025-03-02 15:30:00','2026-12-26 00:00:00'),
 (3,'一个名字特别特别长的','c@example.com',1,'2025-03-03 10:00:00','2026-12-26 00:00:00'),
 (4,'老王','d@example.com',0,'2025-03-04 10:00:00','2026-12-26 00:00:00'),
 (11,'测试号','t@example.com',0,'2026-12-26 10:00:00','2026-12-26 00:00:00');
-- 金额只留一位小数；备注这一列忘了建；排序规则也换了
CREATE TABLE orders (order_no VARCHAR(32) COLLATE utf8mb4_bin PRIMARY KEY, user_id INT, amount DECIMAL(10,1), paid_at DATETIME);
INSERT INTO orders VALUES
 ('D001',1,128.0,'2026-12-25 09:12:03'),('D002',2,60.0,'2026-12-25 09:40:11'),
 ('d003',3,1280.0,'2026-12-25 10:05:27'),('D004',4,35.5,NULL);
-- 忘了建主键，脚本又跑了两遍一部分
CREATE TABLE order_items (order_no VARCHAR(32), seq INT, sku VARCHAR(50), qty INT);
INSERT INTO order_items VALUES ('D001',1,'台灯',1),('D001',2,'灯泡',2),('D001',10,'贴纸',1),('D002',1,'袜子',3),('D002',1,'袜子',3);
CREATE TABLE op_log (user_id INT, action VARCHAR(20), at DATETIME);
INSERT INTO op_log VALUES (1,'登录','2026-12-25 09:00:00');
-- 这张迁对了：1.50 和 1.500 是同一个数；timestamp 改成 datetime，时间也没变
CREATE TABLE regions (id INT PRIMARY KEY, name VARCHAR(20), area DECIMAL(12,3), opened DATE, stamp DATETIME, photo BLOB);
SET sql_mode = '';
INSERT INTO regions SELECT * FROM shop_old.regions;
SET sql_mode = DEFAULT;
CREATE TABLE odd_types LIKE shop_old.odd_types; ALTER TABLE odd_types MODIFY b BIGINT UNSIGNED; INSERT INTO odd_types SELECT * FROM shop_old.odd_types;
CREATE TABLE feature_flags (id INT PRIMARY KEY);
