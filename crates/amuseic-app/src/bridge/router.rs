use super::qobject;
use amuseic_core::router::Route;
use cxx_qt::CxxQtType;
use cxx_qt_lib::QString;
use std::pin::Pin;

pub struct RouterBridgeRust {
    pub(super) current_path: QString,
    pub(super) can_go_back: bool,
    pub(super) can_go_forward: bool,
    pub(super) back_stack: Vec<String>,
    pub(super) forward_stack: Vec<String>,
}

impl Default for RouterBridgeRust {
    fn default() -> Self {
        Self {
            current_path: QString::from("/new"),
            can_go_back: false,
            can_go_forward: false,
            back_stack: Vec::new(),
            forward_stack: Vec::new(),
        }
    }
}

impl qobject::RouterBridge {
    pub fn navigate(mut self: Pin<&mut Self>, path: &QString) -> QString {
        let resolved = Route::parse(&path.to_string()).canonical_path();
        let cur = self.current_path().to_string();
        if resolved != cur {
            let stack = &mut self.as_mut().rust_mut().back_stack;
            stack.push(cur);
            if stack.len() > 100 {
                let excess = stack.len() - 100;
                stack.drain(0..excess);
            }
            self.as_mut().rust_mut().forward_stack.clear();
            self.as_mut().set_current_path(QString::from(&resolved));
            self.as_mut().sync_flags();
        }
        QString::from(&resolved)
    }

    pub fn go_back(mut self: Pin<&mut Self>) -> QString {
        if let Some(prev) = self.as_mut().rust_mut().back_stack.pop() {
            let cur = self.current_path().to_string();
            self.as_mut().rust_mut().forward_stack.push(cur);
            self.as_mut().set_current_path(QString::from(&prev));
            self.as_mut().sync_flags();
            return QString::from(&prev);
        }
        self.current_path().clone()
    }

    pub fn go_forward(mut self: Pin<&mut Self>) -> QString {
        if let Some(next) = self.as_mut().rust_mut().forward_stack.pop() {
            let cur = self.current_path().to_string();
            self.as_mut().rust_mut().back_stack.push(cur);
            self.as_mut().set_current_path(QString::from(&next));
            self.as_mut().sync_flags();
            return QString::from(&next);
        }
        self.current_path().clone()
    }

    fn sync_flags(mut self: Pin<&mut Self>) {
        let back = !self.back_stack.is_empty();
        let fwd = !self.forward_stack.is_empty();
        self.as_mut().set_can_go_back(back);
        self.as_mut().set_can_go_forward(fwd);
    }
}
