pub mod controller;
pub mod instance;
pub mod library_store;
pub mod media_item;
pub mod offline;
pub mod queue;
pub mod resolver;
pub mod storekit;

pub fn crate_name() -> &'static str {
    "amuseic-musickit"
}
