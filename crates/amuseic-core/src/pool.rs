//! Storage shared by the compact library lists.

use bytemuck::NoUninit;
use memmap2::Mmap;
use std::collections::HashMap;
use std::hash::{BuildHasher, Hash, RandomState};
use std::io::{self, Write};
use std::marker::PhantomData;
use std::ops::Deref;

/// Below this a file costs more than it saves.
const MIN_FILE_BYTES: usize = 64 * 1024;

/// A read-only slice kept in an unnamed temporary file, so the system can drop its pages instead of
/// holding them in memory. Small slices, and any the disk has no room for, stay on the heap.
pub(crate) enum FileBacked<T> {
    Heap(Box<[T]>),
    File(Mmap, PhantomData<T>),
}

impl<T> Default for FileBacked<T> {
    fn default() -> Self {
        Self::Heap(Box::default())
    }
}

impl<T: NoUninit> FileBacked<T> {
    pub(crate) fn new(values: Vec<T>) -> Self {
        if size_of_val(values.as_slice()) >= MIN_FILE_BYTES
            && let Ok(map) = write_to_temp_file(bytemuck::cast_slice(&values))
        {
            return Self::File(map, PhantomData);
        }
        Self::Heap(values.into_boxed_slice())
    }
}

fn write_to_temp_file(bytes: &[u8]) -> io::Result<Mmap> {
    let mut file = tempfile::tempfile()?;
    file.write_all(bytes)?;
    // SAFETY: the file has no name and its only handle is dropped here, so nothing can change it.
    unsafe { Mmap::map(&file) }
}

impl<T> Deref for FileBacked<T> {
    type Target = [T];

    fn deref(&self) -> &[T] {
        match self {
            Self::Heap(values) => values,
            // SAFETY: the file holds exactly the bytes of a `[T]`, and a mapping starts on a page
            // boundary, which is aligned for any `T`.
            Self::File(map, _) => unsafe {
                std::slice::from_raw_parts(map.as_ptr().cast(), map.len() / size_of::<T>())
            },
        }
    }
}

/// Slices stored back to back; slice `id` ends at `ends[id]` and starts where the previous one ends.
pub(crate) struct Pool<T> {
    values: FileBacked<T>,
    ends: FileBacked<u32>,
}

impl<T> Default for Pool<T> {
    fn default() -> Self {
        Self {
            values: FileBacked::default(),
            ends: FileBacked::default(),
        }
    }
}

impl<T> Pool<T> {
    pub(crate) fn get(&self, id: u32) -> &[T] {
        slice_at(&self.values, &self.ends, id)
    }

    #[cfg(test)]
    pub(crate) fn len(&self) -> usize {
        self.values.len()
    }
}

impl Pool<u8> {
    /// The string added under `id`. Only for pools filled from whole strings.
    pub(crate) fn text(&self, id: u32) -> &str {
        std::str::from_utf8(self.get(id)).expect("pool text is stored from whole strings")
    }
}

fn slice_at<'a, T>(values: &'a [T], ends: &[u32], id: u32) -> &'a [T] {
    let id = id as usize;
    let start = if id == 0 { 0 } else { ends[id - 1] as usize };
    &values[start..ends[id] as usize]
}

pub(crate) struct PoolBuilder<T> {
    values: Vec<T>,
    ends: Vec<u32>,
    ids: HashMap<u64, u32>,
    hasher: RandomState,
}

impl<T> Default for PoolBuilder<T> {
    fn default() -> Self {
        Self {
            values: Vec::new(),
            ends: Vec::new(),
            ids: HashMap::new(),
            hasher: RandomState::new(),
        }
    }
}

impl<T: NoUninit + Eq + Hash> PoolBuilder<T> {
    pub(crate) fn add(&mut self, slice: &[T]) -> u32 {
        let hash = self.hasher.hash_one(slice);
        if let Some(&id) = self.ids.get(&hash)
            && slice_at(&self.values, &self.ends, id) == slice
        {
            return id;
        }
        let id = to_u32(self.ends.len());
        self.values.extend_from_slice(slice);
        self.ends.push(to_u32(self.values.len()));
        self.ids.insert(hash, id);
        id
    }

    pub(crate) fn finish(self) -> Pool<T> {
        Pool {
            values: FileBacked::new(self.values),
            ends: FileBacked::new(self.ends),
        }
    }
}

fn to_u32(len: usize) -> u32 {
    u32::try_from(len).expect("library text exceeds 4 GB")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn large_slices_live_in_a_file_and_read_back_unchanged() {
        let values: Vec<u32> = (0..50_000).collect();
        let stored = FileBacked::new(values.clone());
        assert!(matches!(stored, FileBacked::File(..)));
        assert_eq!(*stored, *values);
    }

    #[test]
    fn small_slices_stay_on_the_heap() {
        let stored = FileBacked::new(vec![1u32, 2, 3]);
        assert!(matches!(stored, FileBacked::Heap(_)));
        assert_eq!(*stored, [1, 2, 3]);
    }
}
