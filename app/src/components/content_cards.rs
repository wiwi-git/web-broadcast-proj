//! 방송·동영상 카드와 Content 주인 링크. web/src/components/ContentCards.tsx와 같다.

use dioxus::prelude::*;

use crate::api::{self, Broadcast, BroadcastStatus, UserSummary, Video};
use crate::config;
use crate::route::Route;
use crate::time::{format_date, format_duration, format_relative};

/// Content의 주인. Channel 이름을 보이고, 누르면 그 Channel로 간다
#[component]
pub fn ChannelLink(owner: UserSummary) -> Element {
    rsx! {
        Link {
            to: Route::Channel { handle: api::channel_handle(&owner.nickname), page: 0 },
            class: "owner-name channel-link",
            title: "@{owner.nickname}",
            "{owner.channel_name}"
        }
    }
}

/// 카드 전체는 시청 화면으로, 주인 이름만 Channel로 간다. 링크 안에 링크를 넣지 않으려고 둘을 나란히 둔다
#[component]
pub fn VideoCard(video: Video, #[props(default = true)] show_owner: bool) -> Element {
    let thumbnail = video.thumbnail_url.as_deref().map(config::resolve);
    let duration = video.duration_seconds.map(format_duration);
    let date = format_date(&video.created_at);

    rsx! {
        div { class: "video-card",
            Link { to: Route::VideoDetail { id: video.id.clone() }, class: "video-card-link",
                div { class: "thumbnail",
                    if let Some(src) = thumbnail {
                        img { src, alt: "", loading: "lazy" }
                    }
                    if let Some(duration) = duration {
                        span { class: "duration", "{duration}" }
                    }
                }
                h3 { class: "video-card-title", "{video.title}" }
            }
            if show_owner {
                p { class: "meta",
                    ChannelLink { owner: video.owner }
                }
            }
            p { class: "meta", "{date}" }
        }
    }
}

#[component]
pub fn BroadcastCard(broadcast: Broadcast, #[props(default = true)] show_owner: bool) -> Element {
    let live = broadcast.status == BroadcastStatus::Live;
    let when = match (live, &broadcast.started_at, &broadcast.ended_at) {
        (true, Some(started), _) => format!("{} 시작", format_relative(started)),
        (_, _, Some(ended)) => format!("{} 종료", format_date(ended)),
        _ => String::new(),
    };

    rsx! {
        div { class: if live { "video-card" } else { "video-card ended" },
            Link { to: Route::LiveWatch { id: broadcast.id.clone() }, class: "video-card-link",
                div { class: "thumbnail live-thumbnail",
                    span { class: if live { "badge live" } else { "badge" },
                        if live { "LIVE" } else { "종료" }
                    }
                }
                h3 { class: "video-card-title", "{broadcast.title}" }
            }
            if show_owner {
                p { class: "meta",
                    ChannelLink { owner: broadcast.owner }
                }
            }
            p { class: "meta", "{when}" }
        }
    }
}
