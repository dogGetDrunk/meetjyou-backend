# Load test repetition R2

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R2-1 | 1 | 3.71 | 12.16 | PASS | all judged APIs within limits | - | 553/0 |
| R2-2 | 2 | 7.39 | 25.09 | PASS | all judged APIs within limits | - | 567/0 |
| R2-2.5 | 2.5 | 9.28 | 30.27 | PASS | all judged APIs within limits | - | 528/0 |
| R2-3 | 3 | 10.97 | 35.78 | PASS | all judged APIs within limits | - | 546/0 |
| R2-3.5 | 3.5 | 12.62 | 41.08 | PASS | all judged APIs within limits | - | 481/0 |
| R2-4 | 4 | 14.76 | 47.45 | PASS | all judged APIs within limits | - | 519/0 |
| R2-5 | 5 | 18.14 | 60.11 | PASS | all judged APIs within limits | - | 506/0 |
| R2-6 | 6 | 21.68 | 70.58 | PASS | all judged APIs within limits | - | 537/0 |
| R2-8 | 8 | 29.07 | 95.17 | PASS | all judged APIs within limits | - | 489/0 |
| R2-10 | 10 | 33.61 | 114.31 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid}, GET /posts, POST /chat/rooms/{uuid}/read, GET /notification-center/sent-applications, GET /users/me/parties, GET /chat/rooms/{uuid}/messages, GET /posts/author/{uuid}, POST /notification-center/sent-applications/read, GET /users/{uuid}/basic-info, GET /notification-center/notices, POST /notification-center/notices/read, POST /notification-center/received-applications/read, GET /notification-center/received-applications, STOMP SEND echo, WS open /ws-chat | 528/0 |

## Stage R2-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 459 | 116 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 299 | 121 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 66 | 77 | 0.00 | 0 | PASS |
| GET /users/me/parties | 429 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 298 | 56 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 50 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 60 | 52 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 60 | 48 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 60 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 60 | 49 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 11 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 49 | 60 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests | 31 | 140 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 3 | 57 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 3 | 75 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 32 | 54 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 32 | 52 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 32 | 48 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 32 | 94 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 61 | 81 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 49 | 49 | 7.3 |
| app-open | 181 | 181 | 27.1 |
| apply | 31 | 31 | 4.6 |
| chat | 32 | 32 | 4.8 |
| create-party-post | 3 | 3 | 0.4 |
| host-alerts-approve | 11 | 11 | 1.6 |
| lounge-scroll | 94 | 94 | 14.1 |
| my-page | 7 | 7 | 1.0 |
| post-detail | 197 | 197 | 29.5 |
| profile | 63 | 63 | 9.4 |

## Stage R2-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 892 | 113 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 623 | 123 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 130 | 76 | 0.00 | 0 | PASS |
| GET /users/me/parties | 892 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 572 | 56 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 79 | 49 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 25 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 148 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 148 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 148 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 148 | 56 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 32 | 41 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 116 | 57 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 66 | 137 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 14 | 73 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 14 | 78 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 79 | 59 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 79 | 54 | 0.00 | 0 | PASS |
| WS open /ws-chat | 79 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 79 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 154 | 82 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 116 | 116 | 8.7 |
| app-open | 360 | 360 | 27.0 |
| apply | 66 | 66 | 5.0 |
| chat | 79 | 79 | 5.9 |
| create-party-post | 14 | 14 | 1.1 |
| host-alerts-approve | 32 | 32 | 2.4 |
| lounge-scroll | 158 | 158 | 11.9 |
| my-page | 23 | 23 | 1.7 |
| post-detail | 365 | 365 | 27.4 |
| profile | 118 | 118 | 8.9 |

## Stage R2-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1147 | 113 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 765 | 123 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 168 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1103 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 727 | 55 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 48 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 53 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 155 | 60 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 155 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 155 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 155 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 44 | 43 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 111 | 61 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 70 | 152 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 19 | 82 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 90 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 92 | 80 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 92 | 63 | 0.00 | 0 | PASS |
| WS open /ws-chat | 92 | 50 | 0.00 | 0 | PASS |
| STOMP CONNECT | 92 | 93 | 0.00 | 0 | PASS |
| STOMP SEND echo | 184 | 83 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 111 | 111 | 6.6 |
| app-open | 450 | 450 | 26.9 |
| apply | 70 | 70 | 4.2 |
| chat | 92 | 92 | 5.5 |
| create-party-post | 19 | 19 | 1.1 |
| host-alerts-approve | 44 | 44 | 2.6 |
| lounge-scroll | 228 | 228 | 13.6 |
| my-page | 26 | 26 | 1.6 |
| post-detail | 478 | 478 | 28.6 |
| profile | 153 | 153 | 9.2 |

## Stage R2-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1359 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 911 | 130 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 188 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1317 | 57 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 858 | 58 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 67 | 48 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 192 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 192 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 192 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 192 | 65 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 58 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 134 | 54 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 65 | 158 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 227 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 21 | 73 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 21 | 79 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 107 | 81 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 107 | 64 | 0.00 | 0 | PASS |
| WS open /ws-chat | 107 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 107 | 93 | 0.00 | 0 | PASS |
| STOMP SEND echo | 205 | 93 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 134 | 134 | 6.8 |
| app-open | 541 | 541 | 27.4 |
| apply | 65 | 65 | 3.3 |
| chat | 107 | 107 | 5.4 |
| create-party-post | 21 | 21 | 1.1 |
| host-alerts-approve | 58 | 58 | 2.9 |
| lounge-scroll | 256 | 256 | 13.0 |
| my-page | 19 | 19 | 1.0 |
| post-detail | 594 | 594 | 30.1 |
| profile | 180 | 180 | 9.1 |

## Stage R2-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1595 | 113 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1043 | 128 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 207 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1512 | 57 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 957 | 58 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 76 | 89 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 231 | 61 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 231 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 231 | 61 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 231 | 56 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 57 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 174 | 56 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 91 | 149 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 14 | 68 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 14 | 78 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 119 | 76 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 119 | 67 | 0.00 | 0 | PASS |
| WS open /ws-chat | 119 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 119 | 92 | 0.00 | 0 | PASS |
| STOMP SEND echo | 222 | 84 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 174 | 174 | 7.7 |
| app-open | 630 | 630 | 27.7 |
| apply | 91 | 91 | 4.0 |
| chat | 119 | 119 | 5.2 |
| create-party-post | 14 | 14 | 0.6 |
| host-alerts-approve | 57 | 57 | 2.5 |
| lounge-scroll | 321 | 321 | 14.1 |
| my-page | 38 | 38 | 1.7 |
| post-detail | 638 | 638 | 28.1 |
| profile | 190 | 190 | 8.4 |

## Stage R2-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1844 | 120 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1214 | 144 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 243 | 95 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1743 | 60 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1132 | 67 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 143 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 29 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 258 | 64 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 258 | 70 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 258 | 78 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 258 | 68 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 76 | 68 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 182 | 58 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 102 | 177 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 166 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 19 | 131 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 97 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 142 | 82 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 142 | 70 | 0.00 | 0 | PASS |
| WS open /ws-chat | 142 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 142 | 113 | 0.00 | 0 | PASS |
| STOMP SEND echo | 267 | 94 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 182 | 182 | 6.9 |
| app-open | 720 | 720 | 27.1 |
| apply | 102 | 102 | 3.8 |
| chat | 142 | 142 | 5.3 |
| create-party-post | 19 | 19 | 0.7 |
| host-alerts-approve | 76 | 76 | 2.9 |
| lounge-scroll | 385 | 385 | 14.5 |
| my-page | 46 | 46 | 1.7 |
| post-detail | 765 | 765 | 28.8 |
| profile | 219 | 219 | 8.2 |

## Stage R2-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2234 | 132 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1551 | 179 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 298 | 110 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2174 | 79 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1391 | 85 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 61 | 195 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 46 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 370 | 74 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 370 | 84 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 370 | 93 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 370 | 88 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 100 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 270 | 77 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 143 | 219 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 248 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 34 | 95 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 34 | 157 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 170 | 94 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 170 | 88 | 0.00 | 0 | PASS |
| WS open /ws-chat | 170 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 170 | 113 | 0.00 | 0 | PASS |
| STOMP SEND echo | 321 | 121 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 270 | 270 | 8.3 |
| app-open | 900 | 900 | 27.6 |
| apply | 143 | 143 | 4.4 |
| chat | 170 | 170 | 5.2 |
| create-party-post | 34 | 34 | 1.0 |
| host-alerts-approve | 100 | 100 | 3.1 |
| lounge-scroll | 400 | 400 | 12.3 |
| my-page | 52 | 52 | 1.6 |
| post-detail | 922 | 922 | 28.2 |
| profile | 274 | 274 | 8.4 |

## Stage R2-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2687 | 182 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1798 | 237 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 374 | 177 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2598 | 102 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1698 | 104 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 156 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 46 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 393 | 98 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 393 | 101 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 393 | 108 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 393 | 100 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 111 | 92 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 282 | 90 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 182 | 299 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 229 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 28 | 146 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 28 | 167 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 205 | 119 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 205 | 108 | 0.00 | 0 | PASS |
| WS open /ws-chat | 205 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 205 | 160 | 0.00 | 0 | PASS |
| STOMP SEND echo | 405 | 168 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 282 | 282 | 7.2 |
| app-open | 1080 | 1080 | 27.7 |
| apply | 182 | 182 | 4.7 |
| chat | 205 | 205 | 5.3 |
| create-party-post | 28 | 28 | 0.7 |
| host-alerts-approve | 111 | 111 | 2.8 |
| lounge-scroll | 499 | 499 | 12.8 |
| my-page | 60 | 60 | 1.5 |
| post-detail | 1115 | 1115 | 28.6 |
| profile | 341 | 341 | 8.7 |

## Stage R2-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3631 | 491 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2466 | 683 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 456 | 409 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3475 | 278 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2202 | 274 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 69 | 243 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 88 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 569 | 282 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 569 | 285 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 569 | 301 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 569 | 291 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 154 | 262 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 415 | 238 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 254 | 870 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 1007 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 51 | 319 | 0.00 | 0 | PASS |
| POST /posts | 51 | 409 | 0.00 | 0 | PASS |
| GET /chat/rooms/{uuid}/messages | 271 | 482 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 271 | 311 | 0.00 | 0 | PASS |
| WS open /ws-chat | 271 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 271 | 392 | 0.00 | 0 | PASS |
| STOMP SEND echo | 509 | 437 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 415 | 415 | 7.9 |
| app-open | 1441 | 1441 | 27.5 |
| apply | 254 | 254 | 4.9 |
| chat | 271 | 271 | 5.2 |
| create-party-post | 51 | 51 | 1.0 |
| host-alerts-approve | 154 | 154 | 2.9 |
| lounge-scroll | 698 | 698 | 13.3 |
| my-page | 71 | 71 | 1.4 |
| post-detail | 1447 | 1447 | 27.7 |
| profile | 430 | 430 | 8.2 |

## Stage R2-10

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 5256 | 5405 | 0.02 | 0 | FAIL |
| GET /posts/{uuid} | 2739 | 5570 | 0.04 | 0 | FAIL |
| GET /posts/author/{uuid} | 556 | 4981 | 0.00 | 0 | FAIL |
| GET /users/me/parties | 4270 | 4998 | 0.07 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 2538 | 4809 | 0.00 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 71 | 436 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 42 | 107 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 606 | 4802 | 0.00 | 0 | FAIL |
| GET /notification-center/received-applications | 606 | 4446 | 0.00 | 0 | FAIL |
| GET /notification-center/sent-applications | 606 | 5194 | 0.00 | 0 | FAIL |
| POST /notification-center/notices/read | 606 | 4802 | 0.00 | 0 | FAIL |
| POST /notification-center/received-applications/read | 151 | 4779 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 455 | 4900 | 0.22 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 247 | 7248 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 5 | 4900 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 41 | 4960 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 41 | 4982 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 315 | 4991 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 275 | 5312 | 0.00 | 0 | FAIL |
| WS open /ws-chat | 315 | 2657 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 315 | 4571 | 12.70 | 0 | FAIL |
| STOMP SEND echo | 520 | 3640 | 1.15 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 455 | 454 | 7.5 |
| app-open | 1799 | 1796 | 29.5 |
| apply | 247 | 247 | 4.0 |
| chat | 316 | 269 | 5.2 |
| create-party-post | 41 | 41 | 0.7 |
| host-alerts-approve | 151 | 151 | 2.5 |
| lounge-scroll | 800 | 800 | 13.1 |
| my-page | 84 | 84 | 1.4 |
| post-detail | 1698 | 1697 | 27.8 |
| profile | 510 | 510 | 8.4 |

