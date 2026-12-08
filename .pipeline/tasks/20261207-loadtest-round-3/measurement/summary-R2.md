# Load test repetition R2

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R2-1 | 1 | 3.48 | 12.01 | PASS | all judged APIs within limits | - | 500/0 |
| R2-2 | 2 | 7.36 | 23.87 | PASS | all judged APIs within limits | - | 552/0 |
| R2-2.5 | 2.5 | 9.54 | 30.57 | PASS | all judged APIs within limits | - | 536/0 |
| R2-3 | 3 | 10.81 | 35.63 | PASS | all judged APIs within limits | - | 512/0 |
| R2-3.5 | 3.5 | 12.77 | 41.63 | PASS | all judged APIs within limits | - | 518/0 |
| R2-4 | 4 | 14.72 | 48.49 | PASS | all judged APIs within limits | - | 600/87 |
| R2-5 | 5 | 18.51 | 59.73 | PASS | all judged APIs within limits | - | 556/0 |
| R2-6 | 6 | 22.03 | 72.22 | PASS | all judged APIs within limits | - | 527/0 |
| R2-8 | 8 | 29.76 | 95.78 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT | 542/0 |

## Stage R2-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 436 | 188 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 292 | 182 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 57 | 143 | 0.00 | 0 | PASS |
| GET /users/me/parties | 427 | 119 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 267 | 120 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 67 | 102 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 128 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 72 | 127 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 72 | 106 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 72 | 126 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 72 | 120 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 18 | 111 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 54 | 138 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 35 | 176 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 105 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 66 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 31 | 50 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 31 | 133 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 31 | 125 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 31 | 115 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 59 | 133 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 54 | 54 | 8.6 |
| app-open | 180 | 180 | 28.8 |
| apply | 35 | 35 | 5.6 |
| chat | 31 | 31 | 5.0 |
| create-party-post | 5 | 5 | 0.8 |
| host-alerts-approve | 18 | 18 | 2.9 |
| lounge-scroll | 71 | 71 | 11.3 |
| my-page | 13 | 13 | 2.1 |
| post-detail | 169 | 169 | 27.0 |
| profile | 50 | 50 | 8.0 |

## Stage R2-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 912 | 182 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 573 | 180 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 137 | 137 | 0.00 | 0 | PASS |
| GET /users/me/parties | 878 | 117 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 578 | 116 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 72 | 53 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 32 | 53 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 119 | 128 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 119 | 104 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 119 | 119 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 119 | 122 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 27 | 104 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 92 | 109 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 53 | 195 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 6 | 141 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 79 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 76 | 128 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 76 | 116 | 0.00 | 0 | PASS |
| WS open /ws-chat | 76 | 125 | 0.00 | 0 | PASS |
| STOMP CONNECT | 76 | 153 | 0.00 | 0 | PASS |
| STOMP SEND echo | 150 | 144 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 92 | 92 | 6.9 |
| app-open | 360 | 360 | 27.2 |
| apply | 53 | 53 | 4.0 |
| chat | 76 | 76 | 5.7 |
| create-party-post | 6 | 6 | 0.5 |
| host-alerts-approve | 27 | 27 | 2.0 |
| lounge-scroll | 186 | 186 | 14.0 |
| my-page | 23 | 23 | 1.7 |
| post-detail | 378 | 378 | 28.5 |
| profile | 124 | 124 | 9.4 |

## Stage R2-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1174 | 195 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 810 | 198 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 160 | 150 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1072 | 127 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 737 | 129 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 79 | 125 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 29 | 103 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 176 | 135 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 176 | 127 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 176 | 123 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 176 | 114 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 40 | 117 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 136 | 137 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 63 | 262 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 163 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 10 | 123 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 10 | 141 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 81 | 137 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 81 | 130 | 0.00 | 0 | PASS |
| WS open /ws-chat | 81 | 134 | 0.00 | 0 | PASS |
| STOMP CONNECT | 81 | 152 | 0.00 | 0 | PASS |
| STOMP SEND echo | 153 | 178 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 136 | 136 | 7.9 |
| app-open | 450 | 450 | 26.2 |
| apply | 63 | 63 | 3.7 |
| chat | 81 | 81 | 4.7 |
| create-party-post | 10 | 10 | 0.6 |
| host-alerts-approve | 40 | 40 | 2.3 |
| lounge-scroll | 264 | 264 | 15.4 |
| my-page | 25 | 25 | 1.5 |
| post-detail | 501 | 501 | 29.2 |
| profile | 148 | 148 | 8.6 |

## Stage R2-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1376 | 184 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 892 | 183 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 166 | 141 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1327 | 119 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 803 | 124 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 65 | 132 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 97 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 188 | 125 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 188 | 106 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 188 | 131 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 188 | 122 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 122 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 141 | 126 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 86 | 200 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 216 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 11 | 136 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 11 | 84 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 118 | 117 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 118 | 122 | 0.00 | 0 | PASS |
| WS open /ws-chat | 118 | 131 | 0.00 | 0 | PASS |
| STOMP CONNECT | 118 | 144 | 0.00 | 0 | PASS |
| STOMP SEND echo | 236 | 168 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 141 | 141 | 7.2 |
| app-open | 540 | 540 | 27.8 |
| apply | 86 | 86 | 4.4 |
| chat | 118 | 118 | 6.1 |
| create-party-post | 11 | 11 | 0.6 |
| host-alerts-approve | 47 | 47 | 2.4 |
| lounge-scroll | 285 | 285 | 14.7 |
| my-page | 28 | 28 | 1.4 |
| post-detail | 538 | 538 | 27.7 |
| profile | 151 | 151 | 7.8 |

## Stage R2-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1553 | 179 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1114 | 185 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 234 | 130 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1476 | 118 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1018 | 124 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 132 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 101 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 244 | 125 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 244 | 109 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 244 | 119 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 244 | 117 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 62 | 124 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 182 | 122 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 111 | 212 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 215 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 18 | 145 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 18 | 112 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 106 | 97 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 106 | 131 | 0.00 | 0 | PASS |
| WS open /ws-chat | 106 | 131 | 0.00 | 0 | PASS |
| STOMP CONNECT | 106 | 134 | 0.00 | 0 | PASS |
| STOMP SEND echo | 194 | 154 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 182 | 182 | 7.9 |
| app-open | 623 | 623 | 27.1 |
| apply | 111 | 111 | 4.8 |
| chat | 106 | 106 | 4.6 |
| create-party-post | 18 | 18 | 0.8 |
| host-alerts-approve | 62 | 62 | 2.7 |
| lounge-scroll | 289 | 289 | 12.6 |
| my-page | 38 | 38 | 1.7 |
| post-detail | 652 | 652 | 28.4 |
| profile | 217 | 217 | 9.4 |

## Stage R2-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1844 | 182 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1224 | 191 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 246 | 136 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1755 | 117 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1091 | 121 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 67 | 71 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 25 | 119 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 294 | 127 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 294 | 114 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 294 | 109 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 294 | 124 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 87 | 115 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 207 | 118 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 97 | 211 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 173 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 33 | 145 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 33 | 141 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 141 | 113 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 141 | 123 | 0.00 | 0 | PASS |
| WS open /ws-chat | 141 | 130 | 0.00 | 0 | PASS |
| STOMP CONNECT | 141 | 168 | 0.00 | 0 | PASS |
| STOMP SEND echo | 279 | 198 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 207 | 207 | 7.8 |
| app-open | 720 | 720 | 27.2 |
| apply | 97 | 97 | 3.7 |
| chat | 141 | 141 | 5.3 |
| create-party-post | 33 | 33 | 1.2 |
| host-alerts-approve | 87 | 87 | 3.3 |
| lounge-scroll | 371 | 371 | 14.0 |
| my-page | 37 | 37 | 1.4 |
| post-detail | 732 | 732 | 27.6 |
| profile | 225 | 225 | 8.5 |

## Stage R2-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2280 | 215 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1494 | 243 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 315 | 167 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2207 | 129 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1435 | 132 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 247 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 94 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 324 | 135 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 324 | 124 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 324 | 142 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 324 | 118 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 77 | 148 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 247 | 139 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 123 | 278 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 309 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 23 | 79 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 149 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 192 | 126 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 192 | 131 | 0.00 | 0 | PASS |
| WS open /ws-chat | 192 | 126 | 0.00 | 0 | PASS |
| STOMP CONNECT | 192 | 180 | 0.00 | 0 | PASS |
| STOMP SEND echo | 347 | 243 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 247 | 247 | 7.4 |
| app-open | 900 | 900 | 27.0 |
| apply | 123 | 123 | 3.7 |
| chat | 192 | 192 | 5.8 |
| create-party-post | 23 | 23 | 0.7 |
| host-alerts-approve | 77 | 77 | 2.3 |
| lounge-scroll | 457 | 457 | 13.7 |
| my-page | 40 | 40 | 1.2 |
| post-detail | 979 | 979 | 29.4 |
| profile | 293 | 293 | 8.8 |

## Stage R2-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2704 | 225 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1807 | 294 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 391 | 208 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2636 | 141 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1695 | 141 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 214 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 28 | 98 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 424 | 144 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 424 | 153 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 424 | 166 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 424 | 153 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 109 | 156 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 315 | 135 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 167 | 364 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 423 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 30 | 213 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 30 | 248 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 223 | 185 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 223 | 157 | 0.00 | 0 | PASS |
| WS open /ws-chat | 223 | 120 | 0.00 | 0 | PASS |
| STOMP CONNECT | 223 | 257 | 0.00 | 0 | PASS |
| STOMP SEND echo | 424 | 350 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 315 | 315 | 7.9 |
| app-open | 1080 | 1080 | 27.2 |
| apply | 167 | 167 | 4.2 |
| chat | 223 | 223 | 5.6 |
| create-party-post | 30 | 30 | 0.8 |
| host-alerts-approve | 109 | 109 | 2.7 |
| lounge-scroll | 514 | 514 | 13.0 |
| my-page | 77 | 77 | 1.9 |
| post-detail | 1095 | 1095 | 27.6 |
| profile | 356 | 356 | 9.0 |

## Stage R2-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3688 | 466 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2461 | 622 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 507 | 400 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3497 | 272 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2270 | 271 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 264 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 133 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 554 | 275 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 554 | 261 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 554 | 298 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 554 | 285 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 143 | 273 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 411 | 278 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 183 | 745 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 715 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 51 | 316 | 0.00 | 0 | PASS |
| POST /posts | 51 | 391 | 0.00 | 0 | PASS |
| GET /chat/rooms/{uuid}/messages | 284 | 420 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 284 | 356 | 0.00 | 0 | PASS |
| WS open /ws-chat | 284 | 130 | 0.00 | 0 | PASS |
| STOMP CONNECT | 284 | 2755 | 0.00 | 0 | FAIL |
| STOMP SEND echo | 520 | 2774 | 0.00 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 411 | 411 | 7.7 |
| app-open | 1439 | 1439 | 26.9 |
| apply | 183 | 183 | 3.4 |
| chat | 284 | 284 | 5.3 |
| create-party-post | 51 | 51 | 1.0 |
| host-alerts-approve | 143 | 143 | 2.7 |
| lounge-scroll | 759 | 759 | 14.2 |
| my-page | 80 | 80 | 1.5 |
| post-detail | 1547 | 1547 | 28.9 |
| profile | 460 | 460 | 8.6 |

