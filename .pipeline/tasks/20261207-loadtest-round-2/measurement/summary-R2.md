# Load test repetition R2

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R2-1 | 1 | 3.76 | 12.77 | PASS | all judged APIs within limits | - | 516/0 |
| R2-2 | 2 | 7.61 | 24.78 | PASS | all judged APIs within limits | - | 575/0 |
| R2-2.5 | 2.5 | 9.10 | 29.98 | FAIL | limit exceeded | STOMP SEND echo | 440/0 |

## Stage R2-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 447 | 211 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 317 | 184 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 71 | 142 | 0.00 | 0 | PASS |
| GET /users/me/parties | 435 | 114 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 301 | 115 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 76 | 102 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 50 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 76 | 133 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 76 | 124 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 76 | 117 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 76 | 118 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 24 | 117 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 52 | 121 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 27 | 207 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 9 | 145 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 9 | 146 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 33 | 106 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 33 | 107 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 33 | 132 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 33 | 144 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 60 | 157 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 52 | 52 | 7.7 |
| app-open | 180 | 180 | 26.6 |
| apply | 27 | 27 | 4.0 |
| chat | 33 | 33 | 4.9 |
| create-party-post | 9 | 9 | 1.3 |
| host-alerts-approve | 24 | 24 | 3.5 |
| lounge-scroll | 78 | 78 | 11.5 |
| my-page | 8 | 8 | 1.2 |
| post-detail | 201 | 201 | 29.7 |
| profile | 65 | 65 | 9.6 |

## Stage R2-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 936 | 230 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 624 | 201 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 125 | 156 | 0.00 | 0 | PASS |
| GET /users/me/parties | 860 | 116 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 578 | 121 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 75 | 96 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 41 | 66 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 149 | 124 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 149 | 131 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 149 | 116 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 149 | 116 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 25 | 125 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 124 | 139 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 63 | 219 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 8 | 223 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 8 | 146 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 66 | 136 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 66 | 123 | 0.00 | 0 | PASS |
| WS open /ws-chat | 66 | 128 | 0.00 | 0 | PASS |
| STOMP CONNECT | 66 | 143 | 0.00 | 0 | PASS |
| STOMP SEND echo | 134 | 152 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 124 | 124 | 9.1 |
| app-open | 360 | 360 | 26.3 |
| apply | 63 | 63 | 4.6 |
| chat | 66 | 66 | 4.8 |
| create-party-post | 8 | 8 | 0.6 |
| host-alerts-approve | 25 | 25 | 1.8 |
| lounge-scroll | 208 | 208 | 15.2 |
| my-page | 28 | 28 | 2.0 |
| post-detail | 372 | 372 | 27.2 |
| profile | 115 | 115 | 8.4 |

## Stage R2-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1114 | 614 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 777 | 365 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 166 | 318 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1086 | 197 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 724 | 190 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 61 | 120 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 30 | 110 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 167 | 189 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 167 | 185 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 167 | 191 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 167 | 170 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 185 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 120 | 304 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 67 | 926 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 12 | 421 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 457 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 87 | 182 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 87 | 135 | 0.00 | 0 | PASS |
| WS open /ws-chat | 87 | 123 | 0.00 | 0 | PASS |
| STOMP CONNECT | 87 | 272 | 0.00 | 0 | PASS |
| STOMP SEND echo | 165 | 852 | 1.82 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 120 | 120 | 7.3 |
| app-open | 450 | 450 | 27.4 |
| apply | 67 | 67 | 4.1 |
| chat | 87 | 84 | 5.3 |
| create-party-post | 12 | 12 | 0.7 |
| host-alerts-approve | 47 | 47 | 2.9 |
| lounge-scroll | 201 | 201 | 12.2 |
| my-page | 21 | 21 | 1.3 |
| post-detail | 479 | 479 | 29.2 |
| profile | 157 | 157 | 9.6 |

