# Javaweb 打卡板

黑马程序员新版 JavaWeb 200 节的打卡板：网页打卡、周目标、每节的学法和面试题，问 AI 用 DeepSeek，能直接帮你查进度、打卡、改日期。每晚把进度按阶段和模块写成 `progress/javaweb.md`（看）和 `progress/javaweb.json`（给程序和 AI 读）推到仓库。

Spring Boot 3 + MyBatis + MySQL，Java 17。

## 第一次部署

下面的命令都在服务器上执行，代码放在 `~/study-board`。

### 0. 拉代码

仓库是私有的，服务器用一把只管这个仓库的 deploy key：

```bash
ssh-keygen -t ed25519 -f ~/.ssh/study_board -N "" -C study-board
cat ~/.ssh/study_board.pub
```

把输出的公钥加到 GitHub：仓库 Settings → Deploy keys → Add deploy key，勾上 Allow write access（每晚推进度要用）。然后：

```bash
cat >> ~/.ssh/config <<'CFG'
Host github-study-board
  HostName github.com
  User git
  IdentityFile ~/.ssh/study_board
  IdentitiesOnly yes
CFG
git clone git@github-study-board:guxinideng/study-board.git ~/study-board
```

### 1. 装 JDK 17

```bash
# Ubuntu / Debian
sudo apt update && sudo apt install -y openjdk-17-jdk
# CentOS / Rocky / 阿里云 Linux
sudo yum install -y java-17-openjdk-devel
java -version
```

### 2. 建库和账号

```bash
mysql -e "CREATE DATABASE IF NOT EXISTS study_board DEFAULT CHARSET utf8mb4;
CREATE USER IF NOT EXISTS 'board'@'127.0.0.1' IDENTIFIED BY '换成一个密码';
GRANT ALL ON study_board.* TO 'board'@'127.0.0.1';"
```

表不用手动建，程序启动时自己建，课程目录也会自己写进去。

### 3. 写配置

```bash
sudo cp deploy/study-board.env.example /etc/study-board.env
openssl rand -base64 48          # 复制输出，填到 BOARD_SECRET
sudo nano /etc/study-board.env   # 填数据库密码、登录密码、BOARD_SECRET、DeepSeek key
sudo chmod 600 /etc/study-board.env
```

### 4. 打包

```bash
cd ~/study-board
chmod +x mvnw
./mvnw -s .mvn/settings.xml -DskipTests package
```

第一次会下载 Maven 和依赖，走阿里云镜像。

### 5. 开机自启

```bash
sed "s#__USER__#$USER#g; s#__DIR__#$HOME/study-board#g" deploy/study-board.service \
  | sudo tee /etc/systemd/system/study-board.service
sudo systemctl daemon-reload
sudo systemctl enable --now study-board
sudo systemctl status study-board   # 看到 active (running) 就行
journalctl -u study-board -f        # 看日志
```

### 6. 放行端口

云服务器要在控制台的安全组里放行 TCP 8088；机器上有防火墙的再执行：

```bash
sudo ufw allow 8088/tcp                                                       # Ubuntu
sudo firewall-cmd --permanent --add-port=8088/tcp && sudo firewall-cmd --reload  # CentOS
```

然后浏览器打开 `http://服务器IP:8088`，输登录密码。

### 7. 搬旧的打卡记录

服务启动过一次（表建好了）之后：

```bash
mysql < deploy/migrate-old-checkins.sql
```

### 8. 每晚推进度

```bash
cp deploy/progress-push.sh ~/bin/ && chmod +x ~/bin/progress-push.sh
~/bin/progress-push.sh && cat ~/study-board/progress/javaweb.md | head   # 先手动跑一次
crontab -e
# 加一行（服务器是北京时间用 22，UTC 用 14）：
# 0 22 * * * $HOME/bin/progress-push.sh >> $HOME/progress-push.log 2>&1
```

脚本读 `~/.my.cnf` 连数据库，用上面那把 deploy key 推到本仓库，没变化不提交。

## 以后更新

```bash
cd ~/study-board && git pull
./mvnw -s .mvn/settings.xml -DskipTests package
sudo systemctl restart study-board
```

## 关于 HTTP

直接用 `http://IP:8088` 时，登录密码和 cookie 是明文传的，在公共 Wi-Fi 下可能被截获。有域名的话用 `deploy/nginx.conf` 反代并上 HTTPS，然后安全组里关掉 8088。

## 接口

都要先登录（`POST /api/login`，body `{"password": "..."}`），其余接口带 cookie。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | /api/progress | 所有打卡和每周目标 |
| PUT | /api/lessons/{n} | 打卡，body `{"date": "2026-11-30"}` |
| DELETE | /api/lessons/{n} | 取消打卡 |
| PUT | /api/settings/goal | 改每周目标，body `{"weeklyGoal": 10}` |
| POST | /api/ai/chat | 问 AI，返回一行一个 JSON 的流 |
