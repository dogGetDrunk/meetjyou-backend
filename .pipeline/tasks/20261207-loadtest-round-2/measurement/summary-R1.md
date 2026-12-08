# Load test repetition R1

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R1-1 | 1 | 3.60 | 12.60 | PASS | all judged APIs within limits | - | 515/0 |
| R1-2 | 2 | 7.39 | 24.81 | PASS | all judged APIs within limits | - | 513/0 |
| R1-2.5 | 2.5 | 8.95 | 29.53 | PASS | all judged APIs within limits | - | 385/0 |
| R1-3 | 3 | 11.18 | 36.53 | PASS | all judged APIs within limits | - | 545/0 |
| R1-3.5 | 3.5 | 7.85 | 35.51 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts, GET /notification-center/received-applications, GET /posts/{uuid}, GET /chat/rooms/{uuid}/messages, POST /notification-center/notices/read, GET /users/{uuid}/basic-info, GET /users/me/parties, GET /notification-center/sent-applications, GET /posts/author/{uuid}, GET /notification-center/notices, POST /notification-center/sent-applications/read, WS open /ws-chat, POST /posts/img/thumbnail/par/download | 487/0 |

## Stage R1-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 449 | 215 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 301 | 189 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 51 | 142 | 0.00 | 0 | PASS |
| GET /users/me/parties | 448 | 112 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 262 | 110 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 266 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 29 | 53 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 76 | 127 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 76 | 125 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 76 | 129 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 76 | 104 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 17 | 122 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 59 | 134 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 26 | 230 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 6 | 106 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 153 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 41 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 41 | 63 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 41 | 119 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 41 | 147 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 75 | 142 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 59 | 59 | 9.1 |
| app-open | 180 | 180 | 27.8 |
| apply | 26 | 26 | 4.0 |
| chat | 41 | 41 | 6.3 |
| create-party-post | 6 | 6 | 0.9 |
| host-alerts-approve | 17 | 17 | 2.6 |
| lounge-scroll | 83 | 83 | 12.8 |
| my-page | 6 | 6 | 0.9 |
| post-detail | 183 | 183 | 28.2 |
| profile | 47 | 47 | 7.3 |

## Stage R1-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 903 | 235 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 626 | 205 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 129 | 138 | 0.00 | 0 | PASS |
| GET /users/me/parties | 876 | 120 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 567 | 130 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 104 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 41 | 102 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 151 | 122 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 151 | 116 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 151 | 128 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 151 | 131 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 39 | 128 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 112 | 129 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 54 | 222 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 16 | 135 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 16 | 163 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 70 | 114 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 70 | 129 | 0.00 | 0 | PASS |
| WS open /ws-chat | 70 | 128 | 0.00 | 0 | PASS |
| STOMP CONNECT | 70 | 151 | 0.00 | 0 | PASS |
| STOMP SEND echo | 133 | 174 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 112 | 112 | 8.4 |
| app-open | 360 | 360 | 27.0 |
| apply | 54 | 54 | 4.1 |
| chat | 70 | 70 | 5.3 |
| create-party-post | 16 | 16 | 1.2 |
| host-alerts-approve | 39 | 39 | 2.9 |
| lounge-scroll | 167 | 167 | 12.5 |
| my-page | 19 | 19 | 1.4 |
| post-detail | 371 | 371 | 27.9 |
| profile | 123 | 123 | 9.2 |

## Stage R1-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1108 | 345 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 755 | 299 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 146 | 191 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1101 | 133 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 703 | 145 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 52 | 151 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 22 | 105 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 156 | 175 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 156 | 146 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 156 | 141 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 156 | 146 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 46 | 114 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 110 | 136 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 72 | 282 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 223 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 13 | 236 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 13 | 202 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 94 | 150 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 94 | 164 | 0.00 | 0 | PASS |
| WS open /ws-chat | 94 | 132 | 0.00 | 0 | PASS |
| STOMP CONNECT | 94 | 209 | 0.00 | 0 | PASS |
| STOMP SEND echo | 173 | 291 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 110 | 110 | 6.8 |
| app-open | 450 | 450 | 27.9 |
| apply | 72 | 72 | 4.5 |
| chat | 94 | 94 | 5.8 |
| create-party-post | 13 | 13 | 0.8 |
| host-alerts-approve | 46 | 46 | 2.9 |
| lounge-scroll | 195 | 195 | 12.1 |
| my-page | 29 | 29 | 1.8 |
| post-detail | 471 | 471 | 29.2 |
| profile | 131 | 131 | 8.1 |

## Stage R1-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1367 | 600 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 942 | 487 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 201 | 297 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1297 | 201 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 874 | 214 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 201 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 48 | 109 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 214 | 248 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 214 | 202 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 214 | 217 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 214 | 193 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 59 | 231 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 155 | 252 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 81 | 513 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 611 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 19 | 414 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 289 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 98 | 274 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 98 | 277 | 0.00 | 0 | PASS |
| WS open /ws-chat | 98 | 125 | 0.00 | 0 | PASS |
| STOMP CONNECT | 98 | 371 | 0.00 | 0 | PASS |
| STOMP SEND echo | 189 | 475 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 155 | 155 | 7.7 |
| app-open | 541 | 541 | 26.9 |
| apply | 81 | 81 | 4.0 |
| chat | 98 | 98 | 4.9 |
| create-party-post | 19 | 19 | 0.9 |
| host-alerts-approve | 59 | 59 | 2.9 |
| lounge-scroll | 266 | 266 | 13.2 |
| my-page | 38 | 38 | 1.9 |
| post-detail | 572 | 572 | 28.4 |
| profile | 183 | 183 | 9.1 |

## Stage R1-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2201 | 12926 | 6.13 | 0 | FAIL |
| GET /posts/{uuid} | 726 | 11676 | 7.44 | 0 | FAIL |
| GET /posts/author/{uuid} | 119 | 10302 | 5.04 | 0 | FAIL |
| GET /users/me/parties | 1467 | 10581 | 6.07 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 609 | 10714 | 5.75 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 62 | 3541 | 3.23 | 0 | FAIL |
| POST /posts/{uuid}/img/original/par/download | 27 | 5018 | 3.70 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 154 | 10214 | 5.19 | 0 | FAIL |
| GET /notification-center/received-applications | 154 | 11903 | 1.30 | 0 | FAIL |
| GET /notification-center/sent-applications | 154 | 10342 | 3.25 | 0 | FAIL |
| POST /notification-center/notices/read | 154 | 10860 | 5.84 | 0 | FAIL |
| POST /notification-center/received-applications/read | 45 | 11345 | 6.67 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 109 | 10205 | 8.26 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 85 | 15638 | 2.35 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 5410 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 6 | 10789 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 12799 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 97 | 11587 | 2.06 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 11 | 10093 | 9.09 | 0 | INSUFFICIENT |
| WS open /ws-chat | 97 | 6122 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 97 | 4876 | 88.66 | 0 | FAIL |
| STOMP SEND echo | 10 | 4981 | 90.00 | 0 | INSUFFICIENT |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 109 | 76 | 6.0 |
| app-open | 630 | 481 | 34.9 |
| apply | 91 | 77 | 5.0 |
| chat | 104 | 1 | 5.8 |
| create-party-post | 6 | 5 | 0.3 |
| host-alerts-approve | 45 | 34 | 2.5 |
| lounge-scroll | 267 | 249 | 14.8 |
| my-page | 20 | 17 | 1.1 |
| post-detail | 424 | 377 | 23.5 |
| profile | 111 | 96 | 6.1 |

