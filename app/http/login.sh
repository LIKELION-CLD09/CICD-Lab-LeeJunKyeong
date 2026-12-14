#!/bin/sh
# 앱 재시작 후 USER / ADMIN 세션 쿠키를 다시 받는다.
curl -s -o /dev/null -c user.txt -H "Content-Type: application/json" -d '{"email":"user@liontech.com","password":"user1234"}' http://localhost:8080/api/auth/login
curl -s -o /dev/null -c admin.txt -H "Content-Type: application/json" -d '{"email":"admin@liontech.com","password":"admin1234"}' http://localhost:8080/api/auth/login
echo "login done"
