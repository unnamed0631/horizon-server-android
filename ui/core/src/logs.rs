use std::collections::VecDeque;

use crate::model::LogBatch;

#[derive(Debug)]
pub struct LogBuffer {
    lines: VecDeque<String>,
    next_seq: u64,
    first_seq: u64,
    capacity: usize,
}

impl LogBuffer {
    pub fn new(capacity: usize) -> Self {
        Self {
            lines: VecDeque::new(),
            next_seq: 1,
            first_seq: 1,
            capacity,
        }
    }

    pub fn merge(&mut self, batch: LogBatch) {
        if batch.first > self.next_seq {
            self.lines.push_back("!! lines missing".into());
        }
        let skip = self.next_seq.saturating_sub(batch.first) as usize;
        for line in batch.lines.into_iter().skip(skip) {
            self.lines.push_back(line);
        }
        self.next_seq = batch.seq.max(self.next_seq);
        while self.lines.len() > self.capacity {
            self.lines.pop_front();
        }
        self.first_seq = self.next_seq.saturating_sub(self.lines.len() as u64);
    }

    pub fn lines(&self) -> impl DoubleEndedIterator<Item = &String> {
        self.lines.iter()
    }

    pub fn next_seq(&self) -> u64 {
        self.next_seq
    }

    pub fn first_seq(&self) -> u64 {
        self.first_seq
    }

    pub fn is_empty(&self) -> bool {
        self.lines.is_empty()
    }

    pub fn clear(&mut self) {
        self.lines.clear();
        self.next_seq = 1;
        self.first_seq = 1;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn batch(first: u64, seq: u64, lines: &[&str]) -> LogBatch {
        LogBatch {
            first,
            seq,
            lines: lines.iter().map(|line| line.to_string()).collect(),
        }
    }

    #[test]
    fn first_batch_has_no_gap_marker() {
        let mut buffer = LogBuffer::new(10);
        buffer.merge(batch(1, 3, &["a", "b"]));
        let lines: Vec<_> = buffer.lines().cloned().collect();
        assert_eq!(lines, ["a", "b"]);
        assert_eq!(buffer.next_seq(), 3);
    }

    #[test]
    fn overlapping_batch_is_deduplicated() {
        let mut buffer = LogBuffer::new(10);
        buffer.merge(batch(1, 3, &["a", "b"]));
        buffer.merge(batch(2, 4, &["b", "c"]));
        let lines: Vec<_> = buffer.lines().cloned().collect();
        assert_eq!(lines, ["a", "b", "c"]);
    }

    #[test]
    fn gap_inserts_a_marker() {
        let mut buffer = LogBuffer::new(10);
        buffer.merge(batch(1, 3, &["a", "b"]));
        buffer.merge(batch(5, 6, &["e"]));
        let lines: Vec<_> = buffer.lines().cloned().collect();
        assert_eq!(lines, ["a", "b", "!! lines missing", "e"]);
    }

    #[test]
    fn buffer_trims_to_capacity() {
        let mut buffer = LogBuffer::new(3);
        buffer.merge(batch(1, 6, &["a", "b", "c", "d", "e"]));
        let lines: Vec<_> = buffer.lines().cloned().collect();
        assert_eq!(lines, ["c", "d", "e"]);
        assert_eq!(buffer.first_seq(), 3);
    }

    #[test]
    fn clear_resets_the_sequence() {
        let mut buffer = LogBuffer::new(3);
        buffer.merge(batch(1, 2, &["a"]));
        buffer.clear();
        assert!(buffer.is_empty());
        assert_eq!(buffer.next_seq(), 1);
    }
}
